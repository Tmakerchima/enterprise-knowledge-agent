// 声明这个文件属于管理后台与统计分析模块
package com.enterprise.knowledge.admin;

// 引入统计数据盒子、数据库实体、枚举、仓库和权限保安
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

// 后台大屏会计师：负责统计文档数量、搜索记录和 AI 花费账单
@Service
public class AdminAnalyticsService {

    // 公司工作空间数据库仓库
    private final WorkspaceRepository workspaceRepository;
    // 文档资料数据库仓库
    private final DocumentRepository documentRepository;
    // 文档切片数据库仓库
    private final DocumentChunkRepository chunkRepository;
    // 用户员工数据库仓库
    private final UserRepository userRepository;
    // 聊天会话数据库仓库
    private final ConversationRepository conversationRepository;
    // 搜索历史日志仓库
    private final RetrievalLogRepository retrievalLogRepository;
    // 审批工单数据库仓库
    private final ApprovalRequestRepository approvalRequestRepository;
    // AI 接口用量与费用账单仓库
    private final ApiUsageLogRepository usageLogRepository;
    // 权限检查保安
    private final AccessControlService accessControl;

    // 构造方法：把所有统计要查的数据库仓库都交给会计师
    public AdminAnalyticsService(WorkspaceRepository workspaceRepository,
                                 DocumentRepository documentRepository,
                                 DocumentChunkRepository chunkRepository,
                                 UserRepository userRepository,
                                 ConversationRepository conversationRepository,
                                 RetrievalLogRepository retrievalLogRepository,
                                 ApprovalRequestRepository approvalRequestRepository,
                                 ApiUsageLogRepository usageLogRepository,
                                 AccessControlService accessControl) {
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
        // 保存文档仓库
        this.documentRepository = documentRepository;
        // 保存切片仓库
        this.chunkRepository = chunkRepository;
        // 保存用户仓库
        this.userRepository = userRepository;
        // 保存会话仓库
        this.conversationRepository = conversationRepository;
        // 保存检索日志仓库
        this.retrievalLogRepository = retrievalLogRepository;
        // 保存审批单仓库
        this.approvalRequestRepository = approvalRequestRepository;
        // 保存用量账单仓库
        this.usageLogRepository = usageLogRepository;
        // 保存权限保安
        this.accessControl = accessControl;
    }

    // 汇总首页仪表盘上的所有核心数字（超管看全平台，普通人看自家公司）
    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview(UserPrincipal principal) {
        // 如果是全站超级管理员，就把整个平台所有公司的数字全加起来
        if (principal.isGlobalAdmin()) {
            // 数出全平台总共有多少份文档
            long totalDocs = documentRepository.count();
            // 数出已经解析完毕、可以搜索的文档数
            long readyDocs = documentRepository.countByStatus(DocumentStatus.READY);
            // 数出解析失败的文档数
            long failedDocs = documentRepository.countByStatus(DocumentStatus.FAILED);
            // 总数减去成功和失败的，剩下的就是正在排队处理中的文档数
            long processingDocs = Math.max(0L, totalDocs - readyDocs - failedDocs);
            // 数出全平台切出了多少块知识切片
            long totalChunks = chunkRepository.count();
            // 数出全平台总员工数
            long totalUsers = userRepository.count();
            // 数出全平台聊了多少次会话
            long totalConversations = conversationRepository.count();
            // 数出全平台总共搜索了多少次
            long totalQueries = retrievalLogRepository.count();
            // 数出还在等领导拍板的待审批单数量
            long pendingApprovals = approvalRequestRepository.countByStatus(ApprovalStatus.PENDING);
            // 算全平台平均搜索耗时（毫秒），保留一位小数
            double avgLatency = Math.round(retrievalLogRepository.averageLatencyGlobal() * 10.0) / 10.0;
            // 算全平台一共消耗了多少个 AI token
            long totalTokens = usageLogRepository.sumTotalTokensGlobal();
            // 算全平台一共估算花了多少美元
            BigDecimal totalCost = usageLogRepository.sumEstimatedCostGlobal();
            // 数出平台里一共有多少家公司
            long workspaceCount = workspaceRepository.count();

            // 把全平台总账打包返回（globalScope 标为 true）
            return new AdminOverviewResponse(
                    totalDocs, readyDocs, processingDocs, failedDocs, totalChunks,
                    totalUsers, totalConversations, totalQueries, pendingApprovals,
                    avgLatency, totalTokens, totalCost != null ? totalCost : BigDecimal.ZERO,
                    workspaceCount, true
            );
        }

        // 普通管理员或员工只统计自己所在公司的数据
        UUID wsId = principal.workspaceId();
        // 数出本公司总文档数
        long totalDocs = documentRepository.countByWorkspaceId(wsId);
        // 数出本公司已就绪的文档数
        long readyDocs = documentRepository.countByWorkspaceIdAndStatus(wsId, DocumentStatus.READY);
        // 数出本公司解析失败的文档数
        long failedDocs = documentRepository.countByWorkspaceIdAndStatus(wsId, DocumentStatus.FAILED);
        // 算出本公司正在处理中的文档数
        long processingDocs = Math.max(0L, totalDocs - readyDocs - failedDocs);
        // 数出本公司知识切片总数
        long totalChunks = chunkRepository.countByWorkspaceId(wsId);
        // 数出本公司员工总数
        long totalUsers = userRepository.countByWorkspaceId(wsId);
        // 数出本公司聊天会话数
        long totalConversations = conversationRepository.countByWorkspaceId(wsId);
        // 数出本公司搜索总次数
        long totalQueries = retrievalLogRepository.countByWorkspaceId(wsId);
        // 数出本公司待审批的申请单数
        long pendingApprovals = approvalRequestRepository.countByWorkspaceIdAndStatus(wsId, ApprovalStatus.PENDING);
        // 算出本公司平均每次搜索花了多少毫秒（保留一位小数）
        double avgLatency = Math.round(retrievalLogRepository.averageLatencyByWorkspaceId(wsId) * 10.0) / 10.0;
        // 算出本公司总共消耗的 AI token 数
        long totalTokens = usageLogRepository.sumTotalTokensByWorkspaceId(wsId);
        // 算出本公司估算的 AI 总花费
        BigDecimal totalCost = usageLogRepository.sumEstimatedCostByWorkspaceId(wsId);

        // 把本公司账单打包返回（公司数固定为 1，globalScope 为 false）
        return new AdminOverviewResponse(
                totalDocs, readyDocs, processingDocs, failedDocs, totalChunks,
                totalUsers, totalConversations, totalQueries, pendingApprovals,
                avgLatency, totalTokens, totalCost != null ? totalCost : BigDecimal.ZERO,
                1L, false
        );
    }

    // 查最近的知识库搜索记录（用来观察大家常问什么、搜得准不准）
    @Transactional(readOnly = true)
    public List<RetrievalLogDto> getRetrievalLogs(UserPrincipal principal, int limit) {
        // 把条数限制在 1 到 100 之间，防止一次查太多把服务器累垮
        int safeLimit = Math.max(1, Math.min(100, limit));
        // 准备装查出来的搜索日志列表
        List<RetrievalLog> logs;
        // 准备一张“用户编号 -> 邮箱”的速查表，方便前端显示是谁搜的
        Map<UUID, String> emailById;

        // 超级管理员可以查全平台最近的搜索日志
        if (principal.isGlobalAdmin()) {
            // 按时间从新到旧查全平台前 safeLimit 条日志
            logs = retrievalLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
            // 把全平台用户编号和邮箱做成速查表
            emailById = userRepository.findAllByOrderByCreatedAtAsc()
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        // 非超级管理员只能看自家公司的日志（普通员工甚至只能看自己的）
        } else {
            // 本公司管理员看全公司搜索记录，普通员工只看自己搜过的记录
            logs = principal.isAdmin()
                    ? retrievalLogRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId(), PageRequest.of(0, safeLimit))
                    : retrievalLogRepository.findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(principal.workspaceId(), principal.userId(), PageRequest.of(0, safeLimit));
            // 把本公司员工的编号和邮箱做成速查表
            emailById = userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId())
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        }

        // 把每条数据库日志贴上用户邮箱，转换成前端认识的展示卡片
        return logs.stream()
                .map(r -> new RetrievalLogDto(
                        r.getId(), r.getUserId(), emailById.getOrDefault(r.getUserId(), ""),
                        r.getQueryText(), r.getRetrievalMode(), r.getTopK(),
                        r.getResultCount(), r.getTopScore(), r.isGrounded(),
                        r.getLatencyMs(), r.getCreatedAt()
                ))
                .toList();
    }

    // 查 AI 模型调用账单和各环节花钱明细（只有管理员能看）
    @Transactional(readOnly = true)
    public AdminUsageResponse getUsage(UserPrincipal principal, int limit) {
        // 先让保安确认来查账的人必须是管理员
        accessControl.requireAdmin(principal);
        // 把明细条数限制在 1 到 100 条之间
        int safeLimit = Math.max(1, Math.min(100, limit));

        // 声明变量，准备汇总提问字数、回答字数、总字数、总花费和近期明细
        long promptTokens;
        // AI 回答消耗的 token 总数
        long completionTokens;
        // 提问和回答加起来的 token 总数
        long totalTokens;
        // 估算总花费（美元）
        BigDecimal totalCost;
        // 最近一段时间的单次调用流水
        List<ApiUsageLog> recent;

        // 超级管理员汇总全平台的 AI 账单
        if (principal.isGlobalAdmin()) {
            // 统计全平台提问 token 总和
            promptTokens = usageLogRepository.sumPromptTokensGlobal();
            // 统计全平台回答 token 总和
            completionTokens = usageLogRepository.sumCompletionTokensGlobal();
            // 统计全平台全部 token 总和
            totalTokens = usageLogRepository.sumTotalTokensGlobal();
            // 统计全平台估算总美元花费
            totalCost = usageLogRepository.sumEstimatedCostGlobal();
            // 拉取全平台最近 safeLimit 条调用流水
            recent = usageLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
        // 公司管理员只汇总自己公司的 AI 账单
        } else {
            // 取出本公司编号
            UUID wsId = principal.workspaceId();
            // 统计本公司提问 token 总和
            promptTokens = usageLogRepository.sumPromptTokensByWorkspaceId(wsId);
            // 统计本公司回答 token 总和
            completionTokens = usageLogRepository.sumCompletionTokensByWorkspaceId(wsId);
            // 统计本公司全部 token 总和
            totalTokens = usageLogRepository.sumTotalTokensByWorkspaceId(wsId);
            // 统计本公司估算总美元花费
            totalCost = usageLogRepository.sumEstimatedCostByWorkspaceId(wsId);
            // 拉取本公司最近 safeLimit 条调用流水
            recent = usageLogRepository.findByWorkspaceIdOrderByCreatedAtDesc(wsId, PageRequest.of(0, safeLimit));
        }

        // 把近期流水按“操作类型”（比如聊天、向量化）分组，方便画柱状图
        Map<String, List<ApiUsageLog>> grouped = recent.stream().collect(Collectors.groupingBy(ApiUsageLog::getOperation));
        // 算出每一种操作类型调用了几次、耗了多少 token、花了多少钱
        List<UsageByOperationDto> byOp = grouped.entrySet().stream()
                .map(e -> {
                    // 把这一组里所有调用的 token 全部加起来
                    long tokens = e.getValue().stream().mapToLong(ApiUsageLog::getTotalTokens).sum();
                    // 把这一组里所有非空的花费金额精确相加
                    BigDecimal cost = e.getValue().stream()
                            .map(ApiUsageLog::getEstimatedCostUsd)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    // 打包成这一种操作类型的分项小计
                    return new UsageByOperationDto(e.getKey(), e.getValue().size(), tokens, cost);
                })
                // 按操作名称字母顺序排好队
                .sorted(Comparator.comparing(UsageByOperationDto::operation))
                // 收集成列表
                .toList();

        // 把每条原始调用流水转换成前端表格能直接显示的条目
        List<UsageLogItemDto> recentDtos = recent.stream()
                .map(u -> new UsageLogItemDto(
                        u.getId(), u.getUserId(), u.getRunId(), u.getOperation(),
                        u.getProvider(), u.getModelName(), u.getPromptTokens(),
                        u.getCompletionTokens(), u.getTotalTokens(), u.getEstimatedCostUsd(),
                        u.getLatencyMs(), u.isSuccess(), u.getErrorCode(), u.getCreatedAt()
                ))
                .toList();

        // 把总账、分项小计和近期流水全部装进响应盒子返回
        return new AdminUsageResponse(
                promptTokens, completionTokens, totalTokens,
                totalCost != null ? totalCost : BigDecimal.ZERO,
                recent.size(), byOp, recentDtos
        );
    }
}
