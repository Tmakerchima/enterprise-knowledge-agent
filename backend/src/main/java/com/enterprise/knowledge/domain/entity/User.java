// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入部门和用户角色枚举、JPA 映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 users 表，保存每位员工账号的身份卡信息
@Table(name = "users")
public class User {

    // 这位用户的唯一身份证号（主键）
    @Id
    private UUID id;

    // 所属公司空间编号，决定这位员工能进哪家公司的门
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 登录用的电子邮箱，全平台不能重复
    @Column(nullable = false, unique = true, length = 255)
    private String email;

    // 加密打乱后的密码密文，绝不直接存明文密码保护安全
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    // 员工的真实姓名或昵称
    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    // 权限角色，决定他是超级管理员、管理员还是普通成员
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UserRole role;

    // 所属公司部门，默认分在 GENERAL 通用部门
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private Department department = Department.GENERAL;

    // 账号是否启用（如果员工离职可以设成 false 停用）
    @Column(nullable = false)
    private boolean active = true;

    // 账号注册创建的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 账号资料最后一次修改的时间
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 首次入库前自动补齐缺失的编号和时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 获取当前系统时刻
        Instant now = Instant.now();
        // 没填创建时间就设为现在
        if (createdAt == null) createdAt = now;
        // 没填更新时间也设为现在
        if (updatedAt == null) updatedAt = now;
    }

    // 每次修改用户信息前自动刷新更新时间
    @PreUpdate
    void preUpdate() {
        // 把修改时间拨到当前时刻
        updatedAt = Instant.now();
    }

    // 获取用户编号
    public UUID getId() { return id; }
    // 设置用户编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取登录邮箱
    public String getEmail() { return email; }
    // 设置登录邮箱
    public void setEmail(String email) { this.email = email; }
    // 获取加密后的密码密文
    public String getPasswordHash() { return passwordHash; }
    // 设置加密后的密码密文
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    // 获取用户姓名
    public String getFullName() { return fullName; }
    // 设置用户姓名
    public void setFullName(String fullName) { this.fullName = fullName; }
    // 获取用户权限角色
    public UserRole getRole() { return role; }
    // 设置用户权限角色
    public void setRole(UserRole role) { this.role = role; }
    // 获取所属部门
    public Department getDepartment() { return department; }
    // 设置所属部门
    public void setDepartment(Department department) { this.department = department; }
    // 查看账号是否处于启用状态
    public boolean isActive() { return active; }
    // 设置账号启用或停用状态
    public void setActive(boolean active) { this.active = active; }
    // 获取账号创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置账号创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    // 获取账号最后更新时间
    public Instant getUpdatedAt() { return updatedAt; }
    // 设置账号最后更新时间
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
