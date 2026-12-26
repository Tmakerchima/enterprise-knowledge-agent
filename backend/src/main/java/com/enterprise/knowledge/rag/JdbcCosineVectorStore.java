package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Exact cosine similarity VectorStore backed by relational document_chunks.embedding_json.
 * Works identically on standard PostgreSQL (without pgvector extension) and H2.
 * Supports null workspaceId ONLY when invoked for GLOBAL_ADMIN cross-tenant queries.
 */
public class JdbcCosineVectorStore implements VectorStore {

    private static final int INDEX_BATCH_SIZE = 100;

    private final DocumentChunkRepository chunkRepository;

    public JdbcCosineVectorStore(DocumentChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    @Override
    public String mode() {
        return "jdbc";
    }

    @Override
    public void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings) {
        int total = Math.min(chunks.size(), embeddings.size());
        for (int start = 0; start < total; start += INDEX_BATCH_SIZE) {
            int end = Math.min(total, start + INDEX_BATCH_SIZE);
            List<DocumentChunk> batch = new ArrayList<>(end - start);
            for (int i = start; i < end; i++) {
                DocumentChunk chunk = chunks.get(i);
                double[] vec = embeddings.get(i);
                chunk.setEmbeddingJson(VectorMathUtils.toJsonArray(vec));
                chunk.setEmbeddingDimensions(vec.length);
                batch.add(chunk);
            }
            chunkRepository.saveAllAndFlush(batch);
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
        String normalizedCategory = normalizeCategory(category);
        List<DocumentChunk> candidates;
        if (workspaceId == null) {
            candidates = normalizedCategory == null
                    ? chunkRepository.findAllReadyPermittedChunksGlobal(allowedAccessLevels)
                    : chunkRepository.findAllReadyPermittedChunksGlobalByCategory(
                            allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        } else {
            candidates = normalizedCategory == null
                    ? chunkRepository.findReadyPermittedChunks(workspaceId, allowedAccessLevels)
                    : chunkRepository.findReadyPermittedChunksByCategory(
                            workspaceId, allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        }

        List<Map.Entry<UUID, Double>> scored = new ArrayList<>(candidates.size());
        for (DocumentChunk chunk : candidates) {
            double[] chunkVec = VectorMathUtils.parseVectorJson(chunk.getEmbeddingJson());
            if (chunkVec.length != queryVector.length) {
                continue;
            }
            double sim = VectorMathUtils.cosineSimilarity(queryVector, chunkVec);
            scored.add(Map.entry(chunk.getId(), sim));
        }
        scored.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        List<Map.Entry<UUID, Double>> top = scored.stream().limit(Math.max(1, topK)).toList();
        if (top.isEmpty()) {
            return List.of();
        }

        List<UUID> ids = top.stream().map(Map.Entry::getKey).toList();
        List<ChunkLexicalProjection> hydrated = (workspaceId == null)
                ? chunkRepository.findChunkProjectionsByIdsGlobal(ids)
                : chunkRepository.findChunkProjectionsByIds(workspaceId, ids);
        Map<UUID, ChunkLexicalProjection> byId = hydrated.stream()
                .collect(Collectors.toMap(ChunkLexicalProjection::id, p -> p, (a, b) -> a));

        List<ScoredChunk> results = new ArrayList<>(top.size());
        for (var entry : top) {
            ChunkLexicalProjection proj = byId.get(entry.getKey());
            if (proj != null) {
                results.add(new ScoredChunk(proj.id(), proj, entry.getValue()));
            }
        }
        return results;
    }

    @Override
    public void deleteByDocument(UUID workspaceId, UUID documentId) {
        // Chunks are deleted via DocumentChunkRepository
    }

    private String normalizeCategory(String category) {
        return (category == null || category.isBlank()) ? null : category.trim();
    }
}
