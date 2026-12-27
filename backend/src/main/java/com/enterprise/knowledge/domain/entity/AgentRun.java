// 这个文件放在数据库实体文件夹里，对应数据库里的一张表
package com.enterprise.knowledge.domain.entity;

// 引入运行状态枚举、JPA 数据库映射标签、金额、时间和唯一编号工具
import com.enterprise.knowledge.domain.enums.AgentRunState;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类，每个对象对应表里的一行记录
@Entity
// 绑定到数据库里的 agent_runs 表，专门记录 AI 每次跑任务的完整档案
@Table(name = "agent_runs")
public class AgentRun {

    // 这次 AI 任务的唯一身份证号（主键）
    @Id
    private UUID id;

    // 记录这次任务属于哪家公司，不同公司的数据像独立保险箱一样隔开
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 发起这次提问的用户编号
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // 这次任务归属的聊天会话编号，可以为空
    @Column(name = "conversation_id")
    private UUID conversationId;

    // 防重复提交钥匙：相同钥匙重发请求时不会重复执行两次
    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    // 用户这次问的原始问题文字
    @Column(name = "query_text", nullable = false, columnDefinition = "TEXT")
    private String queryText;

    // 当前任务正处在哪一步状态，刚建好时默认是 CREATED
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AgentRunState state = AgentRunState.CREATED;

    // 跳转之前上一个阶段是什么状态，方便回溯轨迹
    @Enumerated(EnumType.STRING)
    @Column(name = "previous_state", length = 40)
    private AgentRunState previousState;

    // 当前正在忙活的具体步骤名称
    @Column(name = "current_step", length = 120)
    private String currentStep;

    // AI 提前规划好的行动计划书（存成 JSON 文本）
    @Column(name = "plan_json", columnDefinition = "TEXT")
    private String planJson;

    // 暂停存档点数据（审批暂停后再继续时从这里读档）
    @Column(name = "checkpoint_json", columnDefinition = "TEXT")
    private String checkpointJson;

    // AI 最终整理出来给用户看的完整答案
    @Column(name = "final_answer", columnDefinition = "TEXT")
    private String finalAnswer;

    // 回答是否有公司资料作依据（true 表示有据可查，不是瞎编的）
    @Column(nullable = false)
    private boolean grounded = true;

    // AI 对自己这次回答的把握程度分数
    @Column(name = "confidence_score")
    private Double confidenceScore;

    // 回答里引用的资料来源列表（存成 JSON 文本）
    @Column(name = "citations_json", columnDefinition = "TEXT")
    private String citationsJson;

    // 用户有没有按下“中途停止”按钮
    @Column(name = "interrupt_requested", nullable = false)
    private boolean interruptRequested;

    // 如果任务失败了，记下简洁的错误代号
    @Column(name = "error_code", length = 80)
    private String errorCode;

    // 如果任务失败了，记下详细的出错原因
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    // 整个任务从开始到结束一共花了多少毫秒
    @Column(name = "total_latency_ms", nullable = false)
    private long totalLatencyMs;

    // 发给大模型阅读的提示词一共消耗了多少个 Token
    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    // 大模型生成回复一共输出了多少个 Token
    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    // 估算这次 AI 任务花了多少美元，精确到小数点后六位
    @Column(name = "estimated_cost_usd", nullable = false, precision = 12, scale = 6)
    private BigDecimal estimatedCostUsd = BigDecimal.ZERO;

    // 这条任务记录创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 这条任务记录最后一次被修改的时间
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 任务真正彻底结束的时间
    @Column(name = "completed_at")
    private Instant completedAt;

    // 第一次存进数据库前自动触发，帮我们把缺的默认值补齐
    @PrePersist
    void prePersist() {
        // 如果还没分配编号，就现场随机生成一个独一无二的 UUID
        if (id == null) id = UUID.randomUUID();
        // 记下此时此刻的系统时间
        Instant now = Instant.now();
        // 没填创建时间就填现在
        if (createdAt == null) createdAt = now;
        // 没填更新时间也填现在
        if (updatedAt == null) updatedAt = now;
        // 没填费用就默认从 0 元起步
        if (estimatedCostUsd == null) estimatedCostUsd = BigDecimal.ZERO;
    }

    // 每次更新这条数据库记录前自动触发，刷新修改时间
    @PreUpdate
    void preUpdate() {
        // 把最后修改时间拨到当前时刻
        updatedAt = Instant.now();
    }

    // 获取任务唯一编号
    public UUID getId() { return id; }
    // 设置任务唯一编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取发起提问的用户编号
    public UUID getUserId() { return userId; }
    // 设置发起提问的用户编号
    public void setUserId(UUID userId) { this.userId = userId; }
    // 获取所属会话编号
    public UUID getConversationId() { return conversationId; }
    // 设置所属会话编号
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }
    // 获取防重复提交的幂等钥匙
    public String getIdempotencyKey() { return idempotencyKey; }
    // 设置防重复提交的幂等钥匙
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    // 获取用户的原始提问内容
    public String getQueryText() { return queryText; }
    // 设置用户的原始提问内容
    public void setQueryText(String queryText) { this.queryText = queryText; }
    // 获取任务当前状态
    public AgentRunState getState() { return state; }
    // 设置任务当前状态
    public void setState(AgentRunState state) { this.state = state; }
    // 获取上一个阶段的状态
    public AgentRunState getPreviousState() { return previousState; }
    // 设置上一个阶段的状态
    public void setPreviousState(AgentRunState previousState) { this.previousState = previousState; }
    // 获取当前正在执行的步骤名
    public String getCurrentStep() { return currentStep; }
    // 设置当前正在执行的步骤名
    public void setCurrentStep(String currentStep) { this.currentStep = currentStep; }
    // 获取 AI 制定的计划 JSON
    public String getPlanJson() { return planJson; }
    // 设置 AI 制定的计划 JSON
    public void setPlanJson(String planJson) { this.planJson = planJson; }
    // 获取暂停恢复用的存档点 JSON
    public String getCheckpointJson() { return checkpointJson; }
    // 设置暂停恢复用的存档点 JSON
    public void setCheckpointJson(String checkpointJson) { this.checkpointJson = checkpointJson; }
    // 获取 AI 生成的最终回答
    public String getFinalAnswer() { return finalAnswer; }
    // 设置 AI 生成的最终回答
    public void setFinalAnswer(String finalAnswer) { this.finalAnswer = finalAnswer; }
    // 查看回答是否有资料依据
    public boolean isGrounded() { return grounded; }
    // 设置回答是否有资料依据
    public void setGrounded(boolean grounded) { this.grounded = grounded; }
    // 获取回答的可信度分数
    public Double getConfidenceScore() { return confidenceScore; }
    // 设置回答的可信度分数
    public void setConfidenceScore(Double confidenceScore) { this.confidenceScore = confidenceScore; }
    // 获取引用资料列表的 JSON
    public String getCitationsJson() { return citationsJson; }
    // 设置引用资料列表的 JSON
    public void setCitationsJson(String citationsJson) { this.citationsJson = citationsJson; }
    // 查看是否收到了中途停止请求
    public boolean isInterruptRequested() { return interruptRequested; }
    // 设置是否请求中途停止任务
    public void setInterruptRequested(boolean interruptRequested) { this.interruptRequested = interruptRequested; }
    // 获取失败时的错误代号
    public String getErrorCode() { return errorCode; }
    // 设置失败时的错误代号
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    // 获取失败时的详细错误信息
    public String getErrorMessage() { return errorMessage; }
    // 设置失败时的详细错误信息
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    // 获取任务总耗时（毫秒）
    public long getTotalLatencyMs() { return totalLatencyMs; }
    // 设置任务总耗时（毫秒）
    public void setTotalLatencyMs(long totalLatencyMs) { this.totalLatencyMs = totalLatencyMs; }
    // 获取输入提示词的 Token 数量
    public int getPromptTokens() { return promptTokens; }
    // 设置输入提示词的 Token 数量
    public void setPromptTokens(int promptTokens) { this.promptTokens = promptTokens; }
    // 获取模型回复的 Token 数量
    public int getCompletionTokens() { return completionTokens; }
    // 设置模型回复的 Token 数量
    public void setCompletionTokens(int completionTokens) { this.completionTokens = completionTokens; }
    // 获取预估花费的美元金额
    public BigDecimal getEstimatedCostUsd() { return estimatedCostUsd; }
    // 设置预估花费的美元金额
    public void setEstimatedCostUsd(BigDecimal estimatedCostUsd) { this.estimatedCostUsd = estimatedCostUsd; }
    // 获取创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    // 获取最后更新时间
    public Instant getUpdatedAt() { return updatedAt; }
    // 设置最后更新时间
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    // 获取任务完成时间
    public Instant getCompletedAt() { return completedAt; }
    // 设置任务完成时间
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
