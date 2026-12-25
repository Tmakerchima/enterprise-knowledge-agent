package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/**
 * Native PostgreSQL pgvector implementation using cosine distance (<=>) operator
 * with strict workspace_id + RBAC access_level SQL filtering.
 */
public class PgVectorStore implements VectorStore {

    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);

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
        // Persist and FLUSH chunk INSERTs before running native pgvector JDBC UPDATEs!
        fallbackStore.indexChunks(chunks, embeddings);
        for (int i = 0; i < chunks.size() && i < embeddings.size(); i++) {
            DocumentChunk chunk = chunks.get(i);
            String vecLiteral = VectorMathUtils.toPgVectorLiteral(embeddings.get(i));
            int updated = jdbcTemplate.update(
                    "UPDATE document_chunks SET embedding_vector = CAST(? AS vector) WHERE id = ? AND workspace_id = ?",
                    vecLiteral, chunk.getId(), chunk.getWorkspaceId()
            );
            if (updated == 0) {
                log.warn("PgVectorStore updated 0 rows for chunk {} in workspace {}", chunk.getId(), chunk.getWorkspaceId());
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
                    WHERE c.workspace_id = ?
                      AND d.workspace_id = ?
                      AND d.status = 'READY'
                      AND c.embedding_vector IS NOT NULL
                      AND c.embedding_dimensions = ?
                      AND c.access_level IN (""").append(placeholders).append(")");

            List<Object> params = new ArrayList<>();
            params.add(vecLiteral);
            params.add(workspaceId);
            params.add(workspaceId);
            params.add(queryVector.length);
            params.addAll(levels);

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
            Map<UUID, DocumentChunk> byId = new HashMap<>();
            chunkRepository.findAllById(ids).forEach(c -> {
                if (c.getWorkspaceId().equals(workspaceId)) {
                    byId.put(c.getId(), c);
                }
            });

            List<ScoredChunk> results = new ArrayList<>();
            for (var entry : ranked) {
                DocumentChunk chunk = byId.get(entry.getKey());
                if (chunk != null) {
                    results.add(new ScoredChunk(chunk, entry.getValue()));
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
