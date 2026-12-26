package com.enterprise.knowledge.admin.dto;

import com.enterprise.knowledge.domain.enums.RetrievalMode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AdminDtos {
    private AdminDtos() {}

    public record HealthResponse(
            String status,
            String database,
            String vectorStoreMode,
            String aiProvider,
            boolean aiConfigured,
            String chatModel,
            String embeddingProvider,
            Instant timestamp
    ) {}

    public record AdminOverviewResponse(
            long totalDocuments,
            long readyDocuments,
            long processingDocuments,
            long failedDocuments,
            long totalChunks,
            long totalUsers,
            long totalConversations,
            long totalQueries,
            long pendingApprovals,
            double avgRetrievalLatencyMs,
            long totalTokens,
            BigDecimal estimatedCostUsd,
            long workspaceCount,
            boolean globalScope
    ) {}

    public record RetrievalLogDto(
            UUID id,
            UUID userId,
            String userEmail,
            String query,
            RetrievalMode mode,
            int topK,
            int resultCount,
            double topScore,
            boolean grounded,
            long latencyMs,
            Instant createdAt
    ) {}

    public record UsageByOperationDto(
            String operation,
            long count,
            long totalTokens,
            BigDecimal estimatedCostUsd
    ) {}

    public record UsageLogItemDto(
            UUID id,
            UUID userId,
            UUID runId,
            String operation,
            String provider,
            String model,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            BigDecimal estimatedCostUsd,
            long latencyMs,
            boolean success,
            String errorCode,
            Instant createdAt
    ) {}

    public record AdminUsageResponse(
            long totalPromptTokens,
            long totalCompletionTokens,
            long totalTokens,
            BigDecimal estimatedCostUsd,
            long requestCount,
            List<UsageByOperationDto> byOperation,
            List<UsageLogItemDto> recentLogs
    ) {}

    public record EvalCaseResultDto(
            String id,
            String category,
            String description,
            String query,
            boolean expectGrounded,
            boolean actualGrounded,
            boolean passed,
            boolean citationMatched,
            boolean keywordMatched,
            boolean rbacLeaked,
            boolean crossTenantLeaked,
            List<String> retrievedFiles,
            List<String> missingKeywords,
            String answerPreview,
            long latencyMs
    ) {}

    public record EvaluationReportResponse(
            int totalCases,
            int passedCases,
            double groundedAccuracy,
            double citationAccuracy,
            double unanswerableRefusalRate,
            int rbacLeakCount,
            int crossTenantLeakCount,
            String aiProvider,
            Instant executedAt,
            List<EvalCaseResultDto> results
    ) {}
}
