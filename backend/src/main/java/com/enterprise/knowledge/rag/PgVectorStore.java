package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Native PostgreSQL pgvector implementation using cosine distance (<=>) operator
 * with strict workspace_id + RBAC access_level SQL filtering (or global cross-tenant
 * mode when workspaceId == null for GLOBAL_ADMIN), batched vector updates,
 * and zero embedding_json heap loading during search.
 */
public class PgVectorStore implements VectorStore {

    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);
    private static final int VECTOR_UPDATE_BATCH_SIZE = 100;
    private static final String UPDATE_VECTOR_SQL =
            "UPDATE document_chunks SET embedding_vector = CAST(? AS vector) WHERE id = ? AND workspace_id = ?";

    private final JdbcTemplate jdbcTemplate;
    private final DocumentChunkRepository chunkRepository;
    private final JdbcCosineVectorStore fallbackStore;

    public PgVectorStore(JdbcTemplate jdbcTemplate,
                         DocumentChunkRepository chunkRepository,
                         JdbcCosineVectorStore fallbackStore) {
        this.jdbcTemplate = jdbcTemplate;
        this.chunkRepository = chunkRepository;
        this.fallbackStore = fallbackStore;
    }

    @Override
    public String mode() {
        return "pgvector";
    }

    public void initializeExtensionAndColumn() {
        jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbcTemplate.execute("ALTER TABLE document_chunks ADD COLUMN IF NOT EXISTS embedding_vector vector");
        int backfilled = jdbcTemplate.update(
                "UPDATE document_chunks SET embedding_vector = CAST(embedding_json AS vector) "
                        + "WHERE embedding_vector IS NULL AND embedding_json IS NOT NULL AND embedding_json LIKE '[%]'");
        log.info("pgvector extension and document_chunks.embedding_vector column verified (backfilled {} chunks)", backfilled);
    }

    @Override
    public void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings) {
        fallbackStore.indexChunks(chunks, embeddings);

        int total = Math.min(chunks.size(), embeddings.size());
        for (int start = 0; start < total; start += VECTOR_UPDATE_BATCH_SIZE) {
            int end = Math.min(total, start + VECTOR_UPDATE_BATCH_SIZE);
            List<Object[]> batchArgs = new ArrayList<>(end - start);
            for (int i = start; i < end; i++) {
                DocumentChunk chunk = chunks.get(i);
                String vecLiteral = VectorMathUtils.toPgVectorLiteral(embeddings.get(i));
                batchArgs.add(new Object[]{vecLiteral, chunk.getId(), chunk.getWorkspaceId()});
            }
            int[] counts = jdbcTemplate.batchUpdate(UPDATE_VECTOR_SQL, batchArgs);
            int missed = 0;
            for (int c : counts) {
                if (c == 0) {
                    missed++;
                }
            }
            if (missed > 0) {
                log.warn("PgVectorStore batchUpdate affected 0 rows for {} of {} chunks", missed, batchArgs.size());
            }
        }
    }

    @Override
    public List<ScoredChunk> searchSimilar(UUID workspaceId,
                                           Set<DocumentAccessLevel> allowedAccessLevels,
                                           String category,
                                           double[] queryVector,
                                           int topK) {
        if (allowedAccessLevels == null || allowedAccessLevels.isEmpty() || queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        try {
            String vecLiteral = VectorMathUtils.toPgVectorLiteral(queryVector);
            List<String> levels = allowedAccessLevels.stream().map(Enum::name).toList();
            String placeholders = String.join(",", Collections.nCopies(levels.size(), "?"));
            boolean hasCategory = category != null && !category.isBlank();

            StringBuilder sql = new StringBuilder("""
                    SELECT c.id::text AS id, (1.0 - (c.embedding_vector <=> CAST(? AS vector))) AS similarity
                    FROM document_chunks c
                    JOIN documents d ON c.document_id = d.id
                    WHERE d.status = 'READY'
                      AND c.embedding_vector IS NOT NULL
                      AND c.embedding_dimensions = ?
                      AND c.access_level IN (""").append(placeholders).append(")");

            List<Object> params = new ArrayList<>();
            params.add(vecLiteral);
            params.add(queryVector.length);
            params.addAll(levels);

            if (workspaceId != null) {
                sql.append(" AND c.workspace_id = ? AND d.workspace_id = ?");
                params.add(workspaceId);
                params.add(workspaceId);
            }

            if (hasCategory) {
                sql.append(" AND LOWER(c.category) = ?");
                params.add(category.trim().toLowerCase(Locale.ROOT));
            }
            sql.append(" ORDER BY c.embedding_vector <=> CAST(? AS vector) ASC LIMIT ?");
            params.add(vecLiteral);
            params.add(Math.max(1, topK));

            List<Map.Entry<UUID, Double>> ranked = jdbcTemplate.query(sql.toString(), (rs, rowNum) ->
                    Map.entry(UUID.fromString(rs.getString("id")), rs.getDouble("similarity")), params.toArray());

            if (ranked.isEmpty()) {
                return List.of();
            }

            List<UUID> ids = ranked.stream().map(Map.Entry::getKey).toList();
            List<ChunkLexicalProjection> hydrated = (workspaceId == null)
                    ? chunkRepository.findChunkProjectionsByIdsGlobal(ids)
                    : chunkRepository.findChunkProjectionsByIds(workspaceId, ids);
            Map<UUID, ChunkLexicalProjection> byId = hydrated.stream()
                    .collect(Collectors.toMap(ChunkLexicalProjection::id, p -> p, (a, b) -> a));

            List<ScoredChunk> results = new ArrayList<>(ranked.size());
            for (var entry : ranked) {
                ChunkLexicalProjection proj = byId.get(entry.getKey());
                if (proj != null) {
                    results.add(new ScoredChunk(proj.id(), proj, entry.getValue()));
                }
            }
            return results;
        } catch (Exception ex) {
            log.warn("PgVectorStore query failed ({}), falling back to exact JDBC cosine similarity", ex.getMessage());
            return fallbackStore.searchSimilar(workspaceId, allowedAccessLevels, category, queryVector, topK);
        }
    }

    @Override
    public void deleteByDocument(UUID workspaceId, UUID documentId) {
        // Rows deleted via DocumentChunkRepository
    }
}
