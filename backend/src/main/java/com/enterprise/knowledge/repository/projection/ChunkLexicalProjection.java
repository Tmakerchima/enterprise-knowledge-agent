package com.enterprise.knowledge.repository.projection;

import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;

import java.util.UUID;

/**
 * Lightweight chunk projection excluding embedding_json and metadata_json to minimize
 * JVM heap pressure when operating at 2,500-10,000+ chunks in constrained containers.
 */
public record ChunkLexicalProjection(
        UUID id,
        UUID workspaceId,
        String workspaceName,
        UUID documentId,
        String documentTitle,
        String fileName,
        DocumentAccessLevel accessLevel,
        String category,
        int pageNumber,
        String sectionTitle,
        int paragraphIndex,
        int chunkIndex,
        String content,
        int tokenCount
) {}
