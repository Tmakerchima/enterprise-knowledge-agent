package com.enterprise.knowledge.rag.dto;

import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.UUID;

public final class RagDtos {
    private RagDtos() {}

    public record KnowledgeSearchRequest(
            @NotBlank(message = "Query must not be blank")
            String query,
            RetrievalMode mode,
            @Min(value = 1, message = "topK must be at least 1")
            @Max(value = 20, message = "topK must be at most 20")
            Integer topK,
            String category,
            DocumentAccessLevel accessLevel,
            UUID workspaceId
    ) {}

    public record RetrievedChunkDto(
            UUID chunkId,
            UUID documentId,
            UUID workspaceId,
            String workspaceName,
            String documentTitle,
            String fileName,
            DocumentAccessLevel accessLevel,
            String category,
            int pageNumber,
            String sectionTitle,
            int paragraphIndex,
            int chunkIndex,
            String content,
            String snippet,
            double vectorScore,
            double keywordScore,
            double rrfScore,
            double finalScore
    ) {}

    public record KnowledgeSearchResponse(
            String query,
            RetrievalMode mode,
            long latencyMs,
            int totalHits,
            List<RetrievedChunkDto> results
    ) {}

    public record CitationDto(
            int index,
            UUID chunkId,
            UUID documentId,
            UUID workspaceId,
            String workspaceName,
            String documentTitle,
            String fileName,
            int pageNumber,
            String sectionTitle,
            String snippet,
            double score,
            DocumentAccessLevel accessLevel
    ) {}
}
