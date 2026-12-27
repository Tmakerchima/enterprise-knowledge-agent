// 声明这个文件存放管理后台接口返回用的数据盒子（DTO）
package com.enterprise.knowledge.admin.dto;

// 引入检索模式枚举、高精度金额、时间和集合工具
import com.enterprise.knowledge.domain.enums.RetrievalMode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 后台大屏、健康检查和评测报告的数据收纳箱
public final class AdminDtos {
    // 私有构造方法：不让外部实例化这个纯容器类
    private AdminDtos() {}

    // 系统健康体检单（告诉监控和前端各项零件运转正不正常）
    public record HealthResponse(
            // 整体健康状态（UP 正常 / DEGRADED 降级）
            String status,
            // 数据库连接状态（UP / DOWN）
            String database,
            // 向量存储当前跑的模式（如 pgvector 或 fallback）
            String vectorStoreMode,
            // 当前对接的 AI 供应商名字
            String aiProvider,
            // AI 钥匙是否已经配置好
            boolean aiConfigured,
            // 当前使用的聊天模型名字
            String chatModel,
            // 当前使用的文本向量化供应商
            String embeddingProvider,
            // 体检生成时间戳
            Instant timestamp
    ) {}

    // 后台首页大屏统计卡片（汇总文档、人数、搜索和花费）
    public record AdminOverviewResponse(
            // 文档总数
            long totalDocuments,
            // 已解析就绪的文档数
            long readyDocuments,
            // 正在后台解析中的文档数
            long processingDocuments,
            // 解析失败的文档数
            long failedDocuments,
            // 知识库总切片数
            long totalChunks,
            // 员工总数
            long totalUsers,
            // 历史聊天会话总数
            long totalConversations,
            // 历史检索总次数
            long totalQueries,
            // 等待审批的申请单数
            long pendingApprovals,
            // 平均每次检索耗时（毫秒）
            double avgRetrievalLatencyMs,
            // 累计消耗的 AI token 总数
            long totalTokens,
            // 累计估算 AI 花费（美元）
            BigDecimal estimatedCostUsd,
            // 统计涵盖的公司工作空间数量
            long workspaceCount,
            // 是否为全平台超管视角
            boolean globalScope
    ) {}

    // 单条知识库搜索历史记录卡片
    public record RetrievalLogDto(
            // 日志编号
            UUID id,
            // 发起搜索的用户编号
            UUID userId,
            // 发起搜索的用户邮箱
            String userEmail,
            // 用户当时搜的提问文本
            String query,
            // 使用的搜索模式（混合/向量/关键词）
            RetrievalMode mode,
            // 要求返回前几条结果
            int topK,
            // 实际召回了多少条切片
            int resultCount,
            // 排第一名的最高相关度得分
            double topScore,
            // 本次检索是否达到了可信依据门槛
            boolean grounded,
            // 本次检索花了多少毫秒
            long latencyMs,
            // 检索发生的时间
            Instant createdAt
    ) {}

    // 按操作类型（聊天、向量化等）统计的 AI 消耗分项小计
    public record UsageByOperationDto(
            // 操作类型名（如 CHAT、EMBEDDING）
            String operation,
            // 该类型一共调用了多少次
            long count,
            // 该类型一共消耗多少 token
            long totalTokens,
            // 该类型估算花费多少美元
            BigDecimal estimatedCostUsd
    ) {}

    // 单次 AI 接口调用的详细流水账条目
    public record UsageLogItemDto(
            // 流水账编号
            UUID id,
            // 触发本次调用的用户编号
            UUID userId,
            // 关联的智能体运行编号
            UUID runId,
            // 操作类型（聊天或向量化）
            String operation,
            // AI 供应商名
            String provider,
            // 具体调用的模型名
            String model,
            // 提问消耗的 token 数
            int promptTokens,
            // AI 回复消耗的 token 数
            int completionTokens,
            // 本次合计 token 数
            int totalTokens,
            // 本次估算花费（美元）
            BigDecimal estimatedCostUsd,
            // 调用耗时（毫秒）
            long latencyMs,
            // 本次调用是否成功
            boolean success,
            // 如果失败了，记录错误码
            String errorCode,
            // 调用发生时间
            Instant createdAt
    ) {}

    // AI 用量与费用总报表（含汇总数字、分类统计和流水明细）
    public record AdminUsageResponse(
            // 累计提问消耗 token
            long totalPromptTokens,
            // 累计回答消耗 token
            long totalCompletionTokens,
            // 累计消耗总 token
            long totalTokens,
            // 累计估算总费用（美元）
            BigDecimal estimatedCostUsd,
            // 本次返回的近期调用条数
            long requestCount,
            // 按操作类型汇总的小计列表
            List<UsageByOperationDto> byOperation,
            // 近期单次调用流水明细
            List<UsageLogItemDto> recentLogs
    ) {}

    // RAG 质量与安全考卷里单道考题的批改结果
    public record EvalCaseResultDto(
            // 考题编号
            String id,
            // 考题所属分类
            String category,
            // 考题说明
            String description,
            // 考题提问内容
            String query,
            // 预期是否应该找到依据回答
            boolean expectGrounded,
            // 实际是否给出了有依据回答
            boolean actualGrounded,
            // 这道题最终是否及格通过
            boolean passed,
            // 参考来源文件是否全部命中
            boolean citationMatched,
            // 必答关键词是否全部包含
            boolean keywordMatched,
            // 是否发生了角色权限越权泄密
            boolean rbacLeaked,
            // 是否发生了跨公司串门泄密
            boolean crossTenantLeaked,
            // 实际搜到的文件名列表
            List<String> retrievedFiles,
            // 漏答的关键词列表
            List<String> missingKeywords,
            // AI 回答的前 240 字预览
            String answerPreview,
            // 本题评测耗时（毫秒）
            long latencyMs
    ) {}

    // 整套 RAG 评测考卷的总成绩单
    public record EvaluationReportResponse(
            // 总考题数
            int totalCases,
            // 通过考题数
            int passedCases,
            // 有依据问答准确率（0~1）
            double groundedAccuracy,
            // 引用来源命中率（0~1）
            double citationAccuracy,
            // 未知问题老实拒答率（0~1）
            double unanswerableRefusalRate,
            // 角色权限泄密总次数（应为 0）
            int rbacLeakCount,
            // 跨租户隔离泄密总次数（应为 0）
            int crossTenantLeakCount,
            // 参与考试的 AI 供应商名
            String aiProvider,
            // 交卷时间
            Instant executedAt,
            // 每道考题的详细批改列表
            List<EvalCaseResultDto> results
    ) {}
}
