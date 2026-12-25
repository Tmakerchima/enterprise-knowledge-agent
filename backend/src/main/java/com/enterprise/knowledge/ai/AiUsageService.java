package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.ai.dto.AiDtos.TokenUsage;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.ApiUsageLog;
import com.enterprise.knowledge.repository.ApiUsageLogRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Service
public class AiUsageService {

    private final ApiUsageLogRepository apiUsageLogRepository;
    private final AppProperties appProperties;

    public AiUsageService(ApiUsageLogRepository apiUsageLogRepository, AppProperties appProperties) {
        this.apiUsageLogRepository = apiUsageLogRepository;
        this.appProperties = appProperties;
    }

    public BigDecimal estimateChatCost(int promptTokens, int completionTokens) {
        BigDecimal promptCost = appProperties.getAi().getPromptCostPer1k()
                .multiply(BigDecimal.valueOf(promptTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        BigDecimal completionCost = appProperties.getAi().getCompletionCostPer1k()
                .multiply(BigDecimal.valueOf(completionTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        return promptCost.add(completionCost);
    }

    public BigDecimal estimateEmbeddingCost(int promptTokens) {
        return appProperties.getAi().getEmbeddingCostPer1k()
                .multiply(BigDecimal.valueOf(promptTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
    }

    public int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int cjkCount = 0;
        int otherChars = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                cjkCount++;
            } else {
                otherChars++;
            }
        }
        return Math.max(1, cjkCount + (otherChars / 4));
    }

    public void recordUsage(UUID workspaceId,
                            UUID userId,
                            UUID runId,
                            String operation,
                            String provider,
                            String modelName,
                            TokenUsage usage,
                            long latencyMs,
                            boolean success,
                            String errorCode) {
        if (workspaceId == null) {
            return;
        }
        ApiUsageLog log = new ApiUsageLog();
        log.setWorkspaceId(workspaceId);
        log.setUserId(userId);
        log.setRunId(runId);
        log.setOperation(operation);
        log.setProvider(provider);
        log.setModelName(modelName);
        log.setPromptTokens(usage != null ? usage.promptTokens() : 0);
        log.setCompletionTokens(usage != null ? usage.completionTokens() : 0);
        log.setTotalTokens(usage != null ? usage.totalTokens() : 0);
        log.setEstimatedCostUsd(usage != null && usage.estimatedCostUsd() != null
                ? usage.estimatedCostUsd() : BigDecimal.ZERO);
        log.setLatencyMs(latencyMs);
        log.setSuccess(success);
        log.setErrorCode(errorCode);
        apiUsageLogRepository.save(log);
    }
}
