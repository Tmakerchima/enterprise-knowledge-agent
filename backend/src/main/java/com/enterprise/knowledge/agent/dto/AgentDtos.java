package com.enterprise.knowledge.agent.dto;

import com.enterprise.knowledge.domain.enums.AgentRunState;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import com.enterprise.knowledge.domain.enums.MessageRole;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.rag.dto.RagDtos.CitationDto;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AgentDtos {
    private AgentDtos() {}

    public record CreateConversationRequest(String title) {}

    public record UpdateConversationRequest(@NotBlank(message = "Title is required") String title) {}

    public record ConversationSummary(
            UUID id,
            String title,
            long messageCount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record ChatMessageDto(
            UUID id,
            MessageRole role,
            String content,
            boolean grounded,
            List<CitationDto> citations,
            UUID agentRunId,
            Instant createdAt
    ) {}

    public record ConversationDetail(
            UUID id,
            String title,
            Instant createdAt,
            Instant updatedAt,
            List<ChatMessageDto> messages
    ) {}

    public record ChatAskRequest(
            UUID conversationId,
            @NotBlank(message = "Message must not be blank")
            String message,
            RetrievalMode retrievalMode,
            @Min(1) @Max(20)
            Integer topK,
            String idempotencyKey,
            UUID workspaceId
    ) {}

    public record UsageSummaryDto(
            int promptTokens,
            int completionTokens,
            int totalTokens,
            BigDecimal estimatedCostUsd
    ) {}

    public record StepTraceDto(
            UUID id,
            int stepOrder,
            AgentRunState fromState,
            AgentRunState toState,
            String stepName,
            String toolName,
            String inputJson,
            String outputJson,
            String status,
            long latencyMs,
            String errorMessage,
            Instant createdAt
    ) {}

    public record ApprovalRequestDto(
            UUID id,
            UUID runId,
            UUID workspaceId,
            UUID requestedBy,
            String requestedByName,
            String toolName,
            String actionSummary,
            String argumentsJson,
            ApprovalStatus status,
            UUID reviewedBy,
            String reviewedByName,
            String reviewComment,
            String resultJson,
            Instant createdAt,
            Instant reviewedAt
    ) {}

    public record ApprovalDecisionRequest(
            @NotNull(message = "approved flag is required")
            Boolean approved,
            String comment
    ) {}

    public record ChatAskResponse(
            UUID conversationId,
            UUID messageId,
            UUID runId,
            AgentRunState state,
            String answer,
            boolean grounded,
            List<CitationDto> citations,
            ApprovalRequestDto pendingApproval,
            List<StepTraceDto> stepTraces,
            UsageSummaryDto usage,
            long latencyMs
    ) {}

    public record AgentRunSummary(
            UUID id,
            UUID conversationId,
            UUID userId,
            String userEmail,
            String userMessage,
            AgentRunState state,
            String currentStep,
            boolean grounded,
            long latencyMs,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record AgentRunDetail(
            UUID id,
            UUID conversationId,
            UUID userId,
            String userMessage,
            AgentRunState state,
            String currentStep,
            boolean interruptRequested,
            String checkpointJson,
            String finalAnswer,
            boolean grounded,
            String errorMessage,
            long latencyMs,
            List<StepTraceDto> stepTraces,
            ApprovalRequestDto pendingApproval,
            UsageSummaryDto usage,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record ApprovalDecisionResponse(
            ApprovalRequestDto approval,
            AgentRunDetail run,
            String answer
    ) {}

    public record ToolDefinitionDto(
            String name,
            String description,
            boolean sensitive,
            Map<String, Object> inputSchema,
            Map<String, Object> outputSchema
    ) {}
}
