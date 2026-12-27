// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入运行状态枚举、JPA 映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.AgentRunState;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 agent_step_traces 表，像行车记录仪一样记下 AI 每一步干了啥
@Table(name = "agent_step_traces")
public class AgentStepTrace {

    // 这条步骤记录的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间的编号，保证各公司轨迹互不串门
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 这一个步骤属于哪一次 AI 总任务
    @Column(name = "agent_run_id", nullable = false)
    private UUID agentRunId;

    // 第几步的序号（1、2、3...），方便按先后顺序回放
    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    // 这一步开始之前任务所处的旧状态
    @Enumerated(EnumType.STRING)
    @Column(name = "from_state", length = 40)
    private AgentRunState fromState;

    // 这一步完成后任务进入的新状态
    @Enumerated(EnumType.STRING)
    @Column(name = "to_state", nullable = false, length = 40)
    private AgentRunState toState;

    // 这一步的易懂名称，比如“制定计划”或“检索资料”
    @Column(name = "step_name", nullable = false, length = 120)
    private String stepName;

    // 如果这一步调用了外部工具，记下工具的名字
    @Column(name = "tool_name", length = 100)
    private String toolName;

    // 喂给这一步的输入参数详情（JSON 格式）
    @Column(name = "input_json", columnDefinition = "TEXT")
    private String inputJson;

    // 这一步跑完吐出来的输出成果（JSON 格式）
    @Column(name = "output_json", columnDefinition = "TEXT")
    private String outputJson;

    // 这一步的执行结果状态，比如 SUCCESS 或 FAILED
    @Column(nullable = false, length = 30)
    private String status;

    // 这一步因为失败重试了多少次
    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    // 单单这一步一共耗时多少毫秒
    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    // 如果这一步出错了，记下具体的报错文字
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    // 记下这一步落盘的时间点
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 首次存库前自动补齐缺失的编号和时间戳
    @PrePersist
    void prePersist() {
        // 如果还没给编号，自动随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 如果还没记时间，就填当前时间
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取步骤记录编号
    public UUID getId() { return id; }
    // 设置步骤记录编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取所属总任务的编号
    public UUID getAgentRunId() { return agentRunId; }
    // 设置所属总任务的编号
    public void setAgentRunId(UUID agentRunId) { this.agentRunId = agentRunId; }
    // 获取步骤顺序号
    public int getStepOrder() { return stepOrder; }
    // 设置步骤顺序号
    public void setStepOrder(int stepOrder) { this.stepOrder = stepOrder; }
    // 获取跳转前的状态
    public AgentRunState getFromState() { return fromState; }
    // 设置跳转前的状态
    public void setFromState(AgentRunState fromState) { this.fromState = fromState; }
    // 获取跳转后的状态
    public AgentRunState getToState() { return toState; }
    // 设置跳转后的状态
    public void setToState(AgentRunState toState) { this.toState = toState; }
    // 获取步骤名称
    public String getStepName() { return stepName; }
    // 设置步骤名称
    public void setStepName(String stepName) { this.stepName = stepName; }
    // 获取调用的工具名称
    public String getToolName() { return toolName; }
    // 设置调用的工具名称
    public void setToolName(String toolName) { this.toolName = toolName; }
    // 获取输入数据 JSON
    public String getInputJson() { return inputJson; }
    // 设置输入数据 JSON
    public void setInputJson(String inputJson) { this.inputJson = inputJson; }
    // 获取输出数据 JSON
    public String getOutputJson() { return outputJson; }
    // 设置输出数据 JSON
    public void setOutputJson(String outputJson) { this.outputJson = outputJson; }
    // 获取这一步的状态文字
    public String getStatus() { return status; }
    // 设置这一步的状态文字
    public void setStatus(String status) { this.status = status; }
    // 获取重试次数
    public int getRetryCount() { return retryCount; }
    // 设置重试次数
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
    // 获取步骤耗时（毫秒）
    public long getLatencyMs() { return latencyMs; }
    // 设置步骤耗时（毫秒）
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    // 获取步骤报错信息
    public String getErrorMessage() { return errorMessage; }
    // 设置步骤报错信息
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    // 获取记录创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置记录创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
