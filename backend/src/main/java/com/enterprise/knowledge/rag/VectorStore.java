package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface VectorStore {

    record ScoredChunk(UUID chunkId, ChunkLexicalProjection chunk, double similarity) {}

    String mode();

    void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings);

    List<ScoredChunk> searchSimilar(UUID workspaceId,
                                    Set<DocumentAccessLevel> allowedAccessLevels,
                                    String category,
                                    double[] queryVector,
                                    int topK);

    void deleteByDocument(UUID workspaceId, UUID documentId);
}
