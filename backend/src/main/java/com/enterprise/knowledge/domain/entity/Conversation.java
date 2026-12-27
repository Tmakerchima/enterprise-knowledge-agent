// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入 JPA 数据库映射标签、时间点和唯一编号工具
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 conversations 表，就像微信左侧列表里的每一个聊天窗口
@Table(name = "conversations")
public class Conversation {

    // 这个聊天窗口的唯一编号（主键）
    @Id
    private UUID id;

    // 这个聊天窗口属于哪家公司空间
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 开启这个聊天窗口的用户编号
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // 聊天窗口的标题，通常取第一句话作为摘要
    @Column(nullable = false, length = 300)
    private String title;

    // 这个对话最初创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 对话里最新发消息或改标题的更新时间
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 存进数据库前自动补齐缺失的编号和时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 获取当前系统时间
        Instant now = Instant.now();
        // 没填创建时间就填现在
        if (createdAt == null) createdAt = now;
        // 没填更新时间也填现在
        if (updatedAt == null) updatedAt = now;
    }

    // 每次修改记录前自动刷新更新时间
    @PreUpdate
    void preUpdate() {
        // 把更新时间刷新成当前时刻
        updatedAt = Instant.now();
    }

    // 获取会话编号
    public UUID getId() { return id; }
    // 设置会话编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取发起对话的用户编号
    public UUID getUserId() { return userId; }
    // 设置发起对话的用户编号
    public void setUserId(UUID userId) { this.userId = userId; }
    // 获取会话标题
    public String getTitle() { return title; }
    // 设置会话标题
    public void setTitle(String title) { this.title = title; }
    // 获取会话创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置会话创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    // 获取会话最后更新时间
    public Instant getUpdatedAt() { return updatedAt; }
    // 设置会话最后更新时间
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
