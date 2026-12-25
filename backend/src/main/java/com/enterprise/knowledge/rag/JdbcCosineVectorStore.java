package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;

import java.util.*;

/**
 * Exact cosine similarity VectorStore backed by relational document_chunks.embedding_json.
 * Works identically on standard PostgreSQL (without pgvector extension) and H2.
 */
public class JdbcCosineVectorStore implements VectorStore {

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
        for (int i = 0; i < chunks.size() && i < embeddings.size(); i++) {
            DocumentChunk chunk = chunks.get(i);
            double[] vec = embeddings.get(i);
            chunk.setEmbeddingJson(VectorMathUtils.toJsonArray(vec));
            chunk.setEmbeddingDimensions(vec.length);
        }
        chunkRepository.saveAllAndFlush(chunks);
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
        List<DocumentChunk> candidates = normalizedCategory == null
                ? chunkRepository.findReadyPermittedChunks(workspaceId, allowedAccessLevels)
                : chunkRepository.findReadyPermittedChunksByCategory(
                        workspaceId, allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));

        List<ScoredChunk> scored = new ArrayList<>(candidates.size());
        for (DocumentChunk chunk : candidates) {
            double[] chunkVec = VectorMathUtils.parseVectorJson(chunk.getEmbeddingJson());
            if (chunkVec.length != queryVector.length) {
                continue;
            }
            double sim = VectorMathUtils.cosineSimilarity(queryVector, chunkVec);
            scored.add(new ScoredChunk(chunk, sim));
        }
        scored.sort((a, b) -> Double.compare(b.similarity(), a.similarity()));
        return scored.stream().limit(Math.max(1, topK)).toList();
    }

    @Override
    public void deleteByDocument(UUID workspaceId, UUID documentId) {
        // Chunks are deleted via DocumentChunkRepository
    }

    private String normalizeCategory(String category) {
        return (category == null || category.isBlank()) ? null : category.trim();
    }
}
