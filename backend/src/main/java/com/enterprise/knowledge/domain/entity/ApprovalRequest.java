// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入审批状态枚举、JPA 映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 approval_requests 表，专门存放需要人类管理员签字的审批单
@Table(name = "approval_requests")
public class ApprovalRequest {

    // 这张审批单的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间编号，不同公司的审批单互相隔离
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 这张审批单是由哪一次 AI 任务暂停后提交的
    @Column(name = "agent_run_id", nullable = false)
    private UUID agentRunId;

    // 最初发起提问的用户编号
    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    // AI 打算执行的敏感工具名称，比如发邮件或建工单
    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    // 给管理员一眼看懂的一句话说明：AI 到底要做什么事
    @Column(name = "action_summary", nullable = false, length = 500)
    private String actionSummary;

    // 准备传给工具的详细参数（JSON 格式），供管理员仔细核对
    @Column(name = "tool_arguments_json", nullable = false, columnDefinition = "TEXT")
    private String toolArgumentsJson;

    // 当前审批状态，刚提交时默认是 PENDING 待审批
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    // 做出同意或拒绝决定的管理员编号
    @Column(name = "decided_by")
    private UUID decidedBy;

    // 管理员审批时留下的批注或拒绝理由
    @Column(name = "decision_comment", columnDefinition = "TEXT")
    private String decisionComment;

    // 审批通过并执行完工具后，保存下来的执行结果（JSON 格式）
    @Column(name = "result_json", columnDefinition = "TEXT")
    private String resultJson;

    // 管理员点击同意或拒绝的具体时间
    @Column(name = "decided_at")
    private Instant decidedAt;

    // 这张审批单提交创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 存库前自动填好缺失的主键编号和创建时间
    @PrePersist
    void prePersist() {
        // 如果还没分配编号，自动生成一个随机 UUID
        if (id == null) id = UUID.randomUUID();
        // 如果还没填创建时间，就设为现在
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取审批单编号
    public UUID getId() { return id; }
    // 设置审批单编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取关联的 AI 任务编号
    public UUID getAgentRunId() { return agentRunId; }
    // 设置关联的 AI 任务编号
    public void setAgentRunId(UUID agentRunId) { this.agentRunId = agentRunId; }
    // 获取申请人用户编号
    public UUID getRequestedBy() { return requestedBy; }
    // 设置申请人用户编号
    public void setRequestedBy(UUID requestedBy) { this.requestedBy = requestedBy; }
    // 获取待审批的工具名称
    public String getToolName() { return toolName; }
    // 设置待审批的工具名称
    public void setToolName(String toolName) { this.toolName = toolName; }
    // 获取操作摘要说明
    public String getActionSummary() { return actionSummary; }
    // 设置操作摘要说明
    public void setActionSummary(String actionSummary) { this.actionSummary = actionSummary; }
    // 获取工具调用参数 JSON
    public String getToolArgumentsJson() { return toolArgumentsJson; }
    // 设置工具调用参数 JSON
    public void setToolArgumentsJson(String toolArgumentsJson) { this.toolArgumentsJson = toolArgumentsJson; }
    // 获取当前审批状态
    public ApprovalStatus getStatus() { return status; }
    // 设置当前审批状态
    public void setStatus(ApprovalStatus status) { this.status = status; }
    // 获取审批人编号
    public UUID getDecidedBy() { return decidedBy; }
    // 设置审批人编号
    public void setDecidedBy(UUID decidedBy) { this.decidedBy = decidedBy; }
    // 获取审批意见备注
    public String getDecisionComment() { return decisionComment; }
    // 设置审批意见备注
    public void setDecisionComment(String decisionComment) { this.decisionComment = decisionComment; }
    // 获取工具执行结果 JSON
    public String getResultJson() { return resultJson; }
    // 设置工具执行结果 JSON
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    // 获取审批决定时间
    public Instant getDecidedAt() { return decidedAt; }
    // 设置审批决定时间
    public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }
    // 获取审批单创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置审批单创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
