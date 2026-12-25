package com.enterprise.knowledge.ai.dto;

import java.math.BigDecimal;
import java.util.List;

public final class AiDtos {
    private AiDtos() {}

    public record AiMessage(String role, String content) {}

    public record TokenUsage(
            int promptTokens,
            int completionTokens,
            int totalTokens,
            BigDecimal estimatedCostUsd
    ) {
        public static TokenUsage zero() {
            return new TokenUsage(0, 0, 0, BigDecimal.ZERO);
        }
    }

    public record AiChatRequest(
            List<AiMessage> messages,
            double temperature,
            int maxTokens,
            boolean groundedEvidencePresent,
            String userQuery
    ) {
        public AiChatRequest(List<AiMessage> messages, boolean groundedEvidencePresent, String userQuery) {
            this(messages, 0.1, 1200, groundedEvidencePresent, userQuery);
        }
    }

    public record AiChatResponse(
            String content,
            String provider,
            String model,
            TokenUsage usage,
            long latencyMs
    ) {}

    public record AiEmbeddingResponse(
            List<double[]> embeddings,
            String provider,
            String model,
            TokenUsage usage,
            long latencyMs
    ) {}
}
