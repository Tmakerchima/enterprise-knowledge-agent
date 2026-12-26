package com.enterprise.knowledge.admin;

import com.enterprise.knowledge.admin.dto.AdminDtos.*;
import com.enterprise.knowledge.domain.entity.ApiUsageLog;
import com.enterprise.knowledge.domain.entity.RetrievalLog;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.repository.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AdminAnalyticsService {

    private final WorkspaceRepository workspaceRepository;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final RetrievalLogRepository retrievalLogRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final ApiUsageLogRepository usageLogRepository;
    private final AccessControlService accessControl;

    public AdminAnalyticsService(WorkspaceRepository workspaceRepository,
                                 DocumentRepository documentRepository,
                                 DocumentChunkRepository chunkRepository,
                                 UserRepository userRepository,
                                 ConversationRepository conversationRepository,
                                 RetrievalLogRepository retrievalLogRepository,
                                 ApprovalRequestRepository approvalRequestRepository,
                                 ApiUsageLogRepository usageLogRepository,
                                 AccessControlService accessControl) {
        this.workspaceRepository = workspaceRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.retrievalLogRepository = retrievalLogRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.usageLogRepository = usageLogRepository;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview(UserPrincipal principal) {
        if (principal.isGlobalAdmin()) {
            long totalDocs = documentRepository.count();
            long readyDocs = documentRepository.countByStatus(DocumentStatus.READY);
            long failedDocs = documentRepository.countByStatus(DocumentStatus.FAILED);
            long processingDocs = Math.max(0L, totalDocs - readyDocs - failedDocs);
            long totalChunks = chunkRepository.count();
            long totalUsers = userRepository.count();
            long totalConversations = conversationRepository.count();
            long totalQueries = retrievalLogRepository.count();
            long pendingApprovals = approvalRequestRepository.countByStatus(ApprovalStatus.PENDING);
            double avgLatency = Math.round(retrievalLogRepository.averageLatencyGlobal() * 10.0) / 10.0;
            long totalTokens = usageLogRepository.sumTotalTokensGlobal();
            BigDecimal totalCost = usageLogRepository.sumEstimatedCostGlobal();
            long workspaceCount = workspaceRepository.count();

            return new AdminOverviewResponse(
                    totalDocs, readyDocs, processingDocs, failedDocs, totalChunks,
                    totalUsers, totalConversations, totalQueries, pendingApprovals,
                    avgLatency, totalTokens, totalCost != null ? totalCost : BigDecimal.ZERO,
                    workspaceCount, true
            );
        }

        UUID wsId = principal.workspaceId();
        long totalDocs = documentRepository.countByWorkspaceId(wsId);
        long readyDocs = documentRepository.countByWorkspaceIdAndStatus(wsId, DocumentStatus.READY);
        long failedDocs = documentRepository.countByWorkspaceIdAndStatus(wsId, DocumentStatus.FAILED);
        long processingDocs = Math.max(0L, totalDocs - readyDocs - failedDocs);
        long totalChunks = chunkRepository.countByWorkspaceId(wsId);
        long totalUsers = userRepository.countByWorkspaceId(wsId);
        long totalConversations = conversationRepository.countByWorkspaceId(wsId);
        long totalQueries = retrievalLogRepository.countByWorkspaceId(wsId);
        long pendingApprovals = approvalRequestRepository.countByWorkspaceIdAndStatus(wsId, ApprovalStatus.PENDING);
        double avgLatency = Math.round(retrievalLogRepository.averageLatencyByWorkspaceId(wsId) * 10.0) / 10.0;
        long totalTokens = usageLogRepository.sumTotalTokensByWorkspaceId(wsId);
        BigDecimal totalCost = usageLogRepository.sumEstimatedCostByWorkspaceId(wsId);

        return new AdminOverviewResponse(
                totalDocs, readyDocs, processingDocs, failedDocs, totalChunks,
                totalUsers, totalConversations, totalQueries, pendingApprovals,
                avgLatency, totalTokens, totalCost != null ? totalCost : BigDecimal.ZERO,
                1L, false
        );
    }

    @Transactional(readOnly = true)
    public List<RetrievalLogDto> getRetrievalLogs(UserPrincipal principal, int limit) {
        int safeLimit = Math.max(1, Math.min(100, limit));
        List<RetrievalLog> logs;
        Map<UUID, String> emailById;

        if (principal.isGlobalAdmin()) {
            logs = retrievalLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
            emailById = userRepository.findAllByOrderByCreatedAtAsc()
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        } else {
            logs = principal.isAdmin()
                    ? retrievalLogRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId(), PageRequest.of(0, safeLimit))
                    : retrievalLogRepository.findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(principal.workspaceId(), principal.userId(), PageRequest.of(0, safeLimit));
            emailById = userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId())
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        }

        return logs.stream()
                .map(r -> new RetrievalLogDto(
                        r.getId(), r.getUserId(), emailById.getOrDefault(r.getUserId(), ""),
                        r.getQueryText(), r.getRetrievalMode(), r.getTopK(),
                        r.getResultCount(), r.getTopScore(), r.isGrounded(),
                        r.getLatencyMs(), r.getCreatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminUsageResponse getUsage(UserPrincipal principal, int limit) {
        accessControl.requireAdmin(principal);
        int safeLimit = Math.max(1, Math.min(100, limit));

        long promptTokens;
        long completionTokens;
        long totalTokens;
        BigDecimal totalCost;
        List<ApiUsageLog> recent;

        if (principal.isGlobalAdmin()) {
            promptTokens = usageLogRepository.sumPromptTokensGlobal();
            completionTokens = usageLogRepository.sumCompletionTokensGlobal();
            totalTokens = usageLogRepository.sumTotalTokensGlobal();
            totalCost = usageLogRepository.sumEstimatedCostGlobal();
            recent = usageLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
        } else {
            UUID wsId = principal.workspaceId();
            promptTokens = usageLogRepository.sumPromptTokensByWorkspaceId(wsId);
            completionTokens = usageLogRepository.sumCompletionTokensByWorkspaceId(wsId);
            totalTokens = usageLogRepository.sumTotalTokensByWorkspaceId(wsId);
            totalCost = usageLogRepository.sumEstimatedCostByWorkspaceId(wsId);
            recent = usageLogRepository.findByWorkspaceIdOrderByCreatedAtDesc(wsId, PageRequest.of(0, safeLimit));
        }

        Map<String, List<ApiUsageLog>> grouped = recent.stream().collect(Collectors.groupingBy(ApiUsageLog::getOperation));
        List<UsageByOperationDto> byOp = grouped.entrySet().stream()
                .map(e -> {
                    long tokens = e.getValue().stream().mapToLong(ApiUsageLog::getTotalTokens).sum();
                    BigDecimal cost = e.getValue().stream()
                            .map(ApiUsageLog::getEstimatedCostUsd)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    return new UsageByOperationDto(e.getKey(), e.getValue().size(), tokens, cost);
                })
                .sorted(Comparator.comparing(UsageByOperationDto::operation))
                .toList();

        List<UsageLogItemDto> recentDtos = recent.stream()
                .map(u -> new UsageLogItemDto(
                        u.getId(), u.getUserId(), u.getRunId(), u.getOperation(),
                        u.getProvider(), u.getModelName(), u.getPromptTokens(),
                        u.getCompletionTokens(), u.getTotalTokens(), u.getEstimatedCostUsd(),
                        u.getLatencyMs(), u.isSuccess(), u.getErrorCode(), u.getCreatedAt()
                ))
                .toList();

        return new AdminUsageResponse(
                promptTokens, completionTokens, totalTokens,
                totalCost != null ? totalCost : BigDecimal.ZERO,
                recent.size(), byOp, recentDtos
        );
    }
}
