// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入 JPA 映射标签、高精度小数金额、时间点和唯一编号工具
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 api_usage_logs 表，就像公司的 AI 账单本，记下每次调大模型的开销
@Table(name = "api_usage_logs")
public class ApiUsageLog {

    // 这条账单记录的唯一编号（主键）
    @Id
    private UUID id;

    // 记账给哪家公司空间
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 是哪位用户触发了这次大模型调用
    @Column(name = "user_id")
    private UUID userId;

    // 这次调用属于哪一次 AI 任务（文档向量化时可能为空）
    @Column(name = "run_id")
    private UUID runId;

    // 干了什么活，比如聊天对话还是把文字转成向量
    @Column(nullable = false, length = 50)
    private String operation;

    // 用的哪家 AI 供应商，比如 openai 或 deepseek
    @Column(nullable = false, length = 50)
    private String provider;

    // 具体调用的模型名字，比如 gpt-4o-mini
    @Column(name = "model_name", nullable = false, length = 120)
    private String modelName;

    // 发送给模型的输入内容用了多少 Token
    @Column(name = "prompt_tokens", nullable = false)
    private int promptTokens;

    // 模型回答输出用了多少 Token
    @Column(name = "completion_tokens", nullable = false)
    private int completionTokens;

    // 输入加输出一共消耗的总 Token 数量
    @Column(name = "total_tokens", nullable = false)
    private int totalTokens;

    // 折算成美元的预估费用，精确到小数点后六位
    @Column(name = "estimated_cost_usd", nullable = false, precision = 12, scale = 6)
    private BigDecimal estimatedCostUsd = BigDecimal.ZERO;

    // 本次接口调用等了多少毫秒才拿到结果
    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    // 这次调用成没成功，默认是成功
    @Column(nullable = false)
    private boolean success = true;

    // 如果调用失败了，记下对方返回的错误代号
    @Column(name = "error_code", length = 80)
    private String errorCode;

    // 记下这笔账单发生的时间点
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 存库前自动补齐缺失的编号、时间和默认费用
    @PrePersist
    void prePersist() {
        // 没给编号就自动生成一个新的 UUID
        if (id == null) id = UUID.randomUUID();
        // 没给时间就填当前时刻
        if (createdAt == null) createdAt = Instant.now();
        // 费用为空时补成 0 美元
        if (estimatedCostUsd == null) estimatedCostUsd = BigDecimal.ZERO;
    }

    // 获取账单记录编号
    public UUID getId() { return id; }
    // 设置账单记录编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取触发调用的用户编号
    public UUID getUserId() { return userId; }
    // 设置触发调用的用户编号
    public void setUserId(UUID userId) { this.userId = userId; }
    // 获取关联的 AI 任务编号
    public UUID getRunId() { return runId; }
    // 设置关联的 AI 任务编号
    public void setRunId(UUID runId) { this.runId = runId; }
    // 获取调用的操作类型
    public String getOperation() { return operation; }
    // 设置调用的操作类型
    public void setOperation(String operation) { this.operation = operation; }
    // 获取 AI 服务提供商名称
    public String getProvider() { return provider; }
    // 设置 AI 服务提供商名称
    public void setProvider(String provider) { this.provider = provider; }
    // 获取使用的模型名称
    public String getModelName() { return modelName; }
    // 设置使用的模型名称
    public void setModelName(String modelName) { this.modelName = modelName; }
    // 获取输入的 Token 数量
    public int getPromptTokens() { return promptTokens; }
    // 设置输入的 Token 数量
    public void setPromptTokens(int promptTokens) { this.promptTokens = promptTokens; }
    // 获取输出的 Token 数量
    public int getCompletionTokens() { return completionTokens; }
    // 设置输出的 Token 数量
    public void setCompletionTokens(int completionTokens) { this.completionTokens = completionTokens; }
    // 获取总消耗的 Token 数量
    public int getTotalTokens() { return totalTokens; }
    // 设置总消耗的 Token 数量
    public void setTotalTokens(int totalTokens) { this.totalTokens = totalTokens; }
    // 获取预估美元费用
    public BigDecimal getEstimatedCostUsd() { return estimatedCostUsd; }
    // 设置预估美元费用
    public void setEstimatedCostUsd(BigDecimal estimatedCostUsd) { this.estimatedCostUsd = estimatedCostUsd; }
    // 获取接口响应耗时（毫秒）
    public long getLatencyMs() { return latencyMs; }
    // 设置接口响应耗时（毫秒）
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    // 查看本次调用是否成功
    public boolean isSuccess() { return success; }
    // 设置本次调用是否成功
    public void setSuccess(boolean success) { this.success = success; }
    // 获取失败时的错误代号
    public String getErrorCode() { return errorCode; }
    // 设置失败时的错误代号
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    // 获取账单创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置账单创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
