// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入发言角色枚举、JPA 数据库映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.MessageRole;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 messages 表，记录聊天窗口里每一条一问一答的对话气泡
@Table(name = "messages")
public class Message {

    // 这条聊天消息的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间编号，确保不同公司的聊天记录互不相见
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 这条消息属于哪一个聊天窗口
    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    // 这句话是谁说的：用户、AI 助手还是系统
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MessageRole role;

    // 这条消息的完整文字内容
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    // 如果是 AI 回复，标记有没有参考公司知识库资料
    @Column(nullable = false)
    private boolean grounded = true;

    // AI 对这条回复的把握程度分数
    @Column(name = "confidence_score")
    private Double confidenceScore;

    // 这条回复背后引用了哪些文档片段（JSON 格式）
    @Column(name = "citations_json", columnDefinition = "TEXT")
    private String citationsJson;

    // 如果是 AI 智能体生成的回复，关联对应的任务编号
    @Column(name = "agent_run_id")
    private UUID agentRunId;

    // 这条消息本身大约占了多少个 Token
    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    // 这条消息发出的准确时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 首次存库前自动填好缺失的主键编号和发送时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 没填时间就设为当前时刻
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取消息编号
    public UUID getId() { return id; }
    // 设置消息编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取所属会话窗口编号
    public UUID getConversationId() { return conversationId; }
    // 设置所属会话窗口编号
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }
    // 获取说话人的身份角色
    public MessageRole getRole() { return role; }
    // 设置说话人的身份角色
    public void setRole(MessageRole role) { this.role = role; }
    // 获取消息正文内容
    public String getContent() { return content; }
    // 设置消息正文内容
    public void setContent(String content) { this.content = content; }
    // 查看回答是否有资料依据
    public boolean isGrounded() { return grounded; }
    // 设置回答是否有资料依据
    public void setGrounded(boolean grounded) { this.grounded = grounded; }
    // 获取回答的可信度分数
    public Double getConfidenceScore() { return confidenceScore; }
    // 设置回答的可信度分数
    public void setConfidenceScore(Double confidenceScore) { this.confidenceScore = confidenceScore; }
    // 获取引用资料列表 JSON
    public String getCitationsJson() { return citationsJson; }
    // 设置引用资料列表 JSON
    public void setCitationsJson(String citationsJson) { this.citationsJson = citationsJson; }
    // 获取关联的 AI 任务编号
    public UUID getAgentRunId() { return agentRunId; }
    // 设置关联的 AI 任务编号
    public void setAgentRunId(UUID agentRunId) { this.agentRunId = agentRunId; }
    // 获取消息的 Token 数量
    public int getTokenCount() { return tokenCount; }
    // 设置消息的 Token 数量
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    // 获取消息发送时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置消息发送时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
