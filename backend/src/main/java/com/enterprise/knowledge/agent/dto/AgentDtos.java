package com.enterprise.knowledge.agent.dto;

// 引入智能体状态、审批状态、消息角色、检索模式枚举，以及引用 DTO、参数校验和基础类型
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

// 智能体与聊天模块的全部数据传输包裹（DTO）总集合：前后端之间传会话、消息、执行轨迹和审批卡都靠它
public final class AgentDtos {
    // 私有构造函数，防止外面把包裹集合类当普通对象实例化
    private AgentDtos() {}

    // 新建对话请求：可选填一个自定义对话标题
    public record CreateConversationRequest(String title) {}

    // 重命名对话请求：新标题不能为空白
    public record UpdateConversationRequest(@NotBlank(message = "Title is required") String title) {}

    // 侧边栏展示的单条历史对话简介卡片
    public record ConversationSummary(
            // 对话唯一编号
            UUID id,
            // 对话标题
            String title,
            // 这场对话里一共聊了多少条消息
            long messageCount,
            // 对话创建时间
            Instant createdAt,
            // 最近一次聊天的更新时间
            Instant updatedAt
    ) {}

    // 聊天窗口里单条消息的气泡数据（提问或 AI 回复）
    public record ChatMessageDto(
            // 消息唯一编号
            UUID id,
            // 发言人角色（用户 USER 或助手 ASSISTANT）
            MessageRole role,
            // 消息正文内容（支持 Markdown）
            String content,
            // 这条回复是否有扎实的知识库依据
            boolean grounded,
            // 回复附带的 [1][2] 知识库引用卡片列表
            List<CitationDto> citations,
            // 关联的智能体执行记录 ID（方便点开看思考步骤轨迹）
            UUID agentRunId,
            // 消息发送时间
            Instant createdAt
    ) {}

    // 点开一场历史对话时返回的完整详情（带全部历史聊天记录）
    public record ConversationDetail(
            // 对话唯一编号
            UUID id,
            // 对话标题
            String title,
            // 对话创建时间
            Instant createdAt,
            // 最后更新时间
            Instant updatedAt,
            // 按时间正序排好的全部历史消息列表
            List<ChatMessageDto> messages
    ) {}

    // 前端发来提问时的请求包裹
    public record ChatAskRequest(
            // 可选的已有对话 ID（不传就自动开一场新对话）
            UUID conversationId,
            // 用户发出的问题文字（不能为空）
            @NotBlank(message = "Message must not be blank")
            String message,
            // 指定的检索模式（HYBRID / VECTOR / KEYWORD）
            RetrievalMode retrievalMode,
            // 希望参考的知识切片上限（1~20 条）
            @Min(1) @Max(20)
            Integer topK,
            // 可选的防重复提交幂等键（连点两次按钮只算一次）
            String idempotencyKey,
            // 可选的目标公司空间 ID（仅全球管理员切换范围时使用）
            UUID workspaceId
    ) {}

    // 本次问答消耗的 Token 数量与预估花费账单摘要
    public record UsageSummaryDto(
            // 提问与参考资料占用的输入 Token 数
            int promptTokens,
            // 大模型生成回答占用的输出 Token 数
            int completionTokens,
            // 输入加输出的总 Token 数
            int totalTokens,
            // 估算花费的美元金额
            BigDecimal estimatedCostUsd
    ) {}

    // 智能体执行轨迹里的单步记录：像火车站时刻表一样记下从哪站到哪站、调用了什么工具、花了多久
    public record StepTraceDto(
            // 步骤轨迹唯一编号
            UUID id,
            // 第几步执行（1, 2, 3...）
            int stepOrder,
            // 这一步开始前的状态机节点
            AgentRunState fromState,
            // 这一步结束后的状态机节点
            AgentRunState toState,
            // 步骤名称（如 PLAN / RETRIEVE / TOOL_EXECUTE）
            String stepName,
            // 这一步用到的工具名（如果有的话）
            String toolName,
            // 传给这一步或工具的参数 JSON
            String inputJson,
            // 这一步产出的结果 JSON
            String outputJson,
            // 执行结果状态（SUCCESS / FAILED / PENDING_APPROVAL 等）
            String status,
            // 这一步耗时毫秒数
            long latencyMs,
            // 如果出错，记下具体报错信息
            String errorMessage,
            // 这一步发生的时间戳
            Instant createdAt
    ) {}

    // 敏感操作的人工审批卡片详情（例如发布全员政策通知前等待管理员点头）
    public record ApprovalRequestDto(
            // 审批单唯一编号
            UUID id,
            // 关联的智能体运行任务 ID
            UUID runId,
            // 所属公司工作空间 ID
            UUID workspaceId,
            // 发起申请的员工 ID
            UUID requestedBy,
            // 发起申请的员工姓名
            String requestedByName,
            // 申请执行的敏感工具名称
            String toolName,
            // 给管理员一眼看懂的操作内容摘要
            String actionSummary,
            // 即将传给工具的完整参数 JSON
            String argumentsJson,
            // 当前审批状态（PENDING / APPROVED / REJECTED）
            ApprovalStatus status,
            // 审核通过或拒绝的管理员 ID
            UUID reviewedBy,
            // 审核管理员的姓名
            String reviewedByName,
            // 管理员写下的审批意见
            String reviewComment,
            // 批准并执行完毕后的工具返回结果 JSON
            String resultJson,
            // 审批单创建时间
            Instant createdAt,
            // 管理员做出审批决定的时间
            Instant reviewedAt
    ) {}

    // 管理员点击“同意”或“驳回”审批时提交的决定包裹
    public record ApprovalDecisionRequest(
            // true 表示批准放行，false 表示驳回取消（必填）
            @NotNull(message = "approved flag is required")
            Boolean approved,
            // 可选的审批备注说明
            String comment
    ) {}

    // 同步问答接口 /chat/ask 返回的大礼包：含最终答案、引用、待审卡片、每步轨迹和耗时账单
    public record ChatAskResponse(
            // 所属对话 ID
            UUID conversationId,
            // 本次 AI 回复保存后的消息 ID
            UUID messageId,
            // 本次智能体执行任务 ID
            UUID runId,
            // 最终停留的状态机状态（如 COMPLETED 或 AWAITING_APPROVAL）
            AgentRunState state,
            // AI 最终生成的回答正文
            String answer,
            // 回答是否有充分知识库证据支撑
            boolean grounded,
            // 回答引用的知识库出处卡片列表
            List<CitationDto> citations,
            // 若触发敏感操作则附上待审批卡片，否则为 null
            ApprovalRequestDto pendingApproval,
            // 完整透明的智能体每步执行轨迹
            List<StepTraceDto> stepTraces,
            // Token 消耗与花费账单
            UsageSummaryDto usage,
            // 整次问答端到端总耗时（毫秒）
            long latencyMs
    ) {}

    // 历史运行记录列表里的单条智能体任务摘要
    public record AgentRunSummary(
            // 任务唯一编号
            UUID id,
            // 关联对话 ID
            UUID conversationId,
            // 发起用户 ID
            UUID userId,
            // 发起用户邮箱
            String userEmail,
            // 当时用户问的原话
            String userMessage,
            // 当前或最终运行状态
            AgentRunState state,
            // 停留在哪一步
            String currentStep,
            // 回答是否有据可查
            boolean grounded,
            // 总耗时（毫秒）
            long latencyMs,
            // 创建时间
            Instant createdAt,
            // 最后更新时间
            Instant updatedAt
    ) {}

    // 点开单条智能体运行记录时的全量排错与恢复详情
    public record AgentRunDetail(
            // 任务唯一编号
            UUID id,
            // 关联对话 ID
            UUID conversationId,
            // 发起用户 ID
            UUID userId,
            // 用户原问题
            String userMessage,
            // 当前状态机节点
            AgentRunState state,
            // 当前所处步骤名称
            String currentStep,
            // 是否收到了用户点击的“暂停/中断”请求
            boolean interruptRequested,
            // 断电或中断时存下的检查点快照 JSON，用来断点续跑
            String checkpointJson,
            // 最终拼出的答案内容
            String finalAnswer,
            // 是否有知识库依据
            boolean grounded,
            // 如果任务失败，这里记录失败原因
            String errorMessage,
            // 总耗时（毫秒）
            long latencyMs,
            // 所有历史执行步骤轨迹列表
            List<StepTraceDto> stepTraces,
            // 如果正在等待审批，附上关联的审批单
            ApprovalRequestDto pendingApproval,
            // Token 与费用账单
            UsageSummaryDto usage,
            // 创建时间
            Instant createdAt,
            // 最后更新时间
            Instant updatedAt
    ) {}

    // 管理员处理完审批单后返回的组合结果：最新的审批单 + 推进后的任务详情 + 生成的新回复
    public record ApprovalDecisionResponse(
            // 更新状态后的审批单详情
            ApprovalRequestDto approval,
            // 审批触发后续执行后的智能体任务详情
            AgentRunDetail run,
            // 告知用户审批结果和执行结论的文本回答
            String answer
    ) {}

    // 向前端或调用方公开展示的工具说明书（含名称、是否敏感、输入输出 JSON Schema 体检表）
    public record ToolDefinitionDto(
            // 工具代号（如 rag_search、reimbursement_calculator）
            String name,
            // 工具用途说明
            String description,
            // 是否属于需要人类管理员点头的敏感工具
            boolean sensitive,
            // 输入参数 JSON Schema 校验规则表
            Map<String, Object> inputSchema,
            // 输出结果 JSON Schema 结构表
            Map<String, Object> outputSchema
    ) {}
}