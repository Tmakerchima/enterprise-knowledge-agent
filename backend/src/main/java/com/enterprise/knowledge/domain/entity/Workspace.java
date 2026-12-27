// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入 JPA 数据库映射标签、时间点和唯一编号工具
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 workspaces 表，每一行代表一家独立的公司或团队空间
@Table(name = "workspaces")
public class Workspace {

    // 这家公司空间的唯一编号（主键）
    @Id
    private UUID id;

    // 公司或团队的展示名称，比如“星辰科技有限公司”
    @Column(nullable = false, length = 200)
    private String name;

    // 用来拼网址的英文短代号，全平台唯一，比如 acme-corp
    @Column(nullable = false, unique = true, length = 120)
    private String slug;

    // 订阅的会员套餐等级，默认是 ENTERPRISE 企业版
    @Column(nullable = false, length = 50)
    private String plan = "ENTERPRISE";

    // 这个公司空间创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 空间资料最后一次更新的时间
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 首次入库前自动补齐缺失的编号和时间戳
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 获取当前系统时间
        Instant now = Instant.now();
        // 没填创建时间就设为现在
        if (createdAt == null) createdAt = now;
        // 没填更新时间也设为现在
        if (updatedAt == null) updatedAt = now;
    }

    // 每次更新空间信息前自动刷新修改时间
    @PreUpdate
    void preUpdate() {
        // 把更新时间刷新到当前时刻
        updatedAt = Instant.now();
    }

    // 获取公司空间编号
    public UUID getId() { return id; }
    // 设置公司空间编号
    public void setId(UUID id) { this.id = id; }
    // 获取公司空间名称
    public String getName() { return name; }
    // 设置公司空间名称
    public void setName(String name) { this.name = name; }
    // 获取唯一英文短代号
    public String getSlug() { return slug; }
    // 设置唯一英文短代号
    public void setSlug(String slug) { this.slug = slug; }
    // 获取订阅套餐名称
    public String getPlan() { return plan; }
    // 设置订阅套餐名称
    public void setPlan(String plan) { this.plan = plan; }
    // 获取创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    // 获取最后更新时间
    public Instant getUpdatedAt() { return updatedAt; }
    // 设置最后更新时间
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
