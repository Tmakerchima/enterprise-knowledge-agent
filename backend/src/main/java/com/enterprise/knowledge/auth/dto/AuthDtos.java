// 声明这个文件存放认证与工作空间接口的传输数据盒子（DTO）
package com.enterprise.knowledge.auth.dto;

// 引入实体、枚举、JSON 过滤注解和表单校验规则
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 装满各种请求单和回执单的收纳箱（纯工具容器类，不让外部实例化）
public final class AuthDtos {
    // 私有构造方法：锁死入口，防止别人无意义地 new AuthDtos()
    private AuthDtos() {}

    // 新公司老板注册时填的申请表
    public record RegisterRequest(
            // 公司名称：不能为空，长度要在 2 到 180 个字之间
            @NotBlank(message = "Workspace name is required")
            @Size(min = 2, max = 180, message = "Workspace name must be between 2 and 180 characters")
            String workspaceName,

            // 创始人姓名：不能为空，1 到 120 字
            @NotBlank(message = "Full name is required")
            @Size(min = 1, max = 120, message = "Full name must be between 1 and 120 characters")
            String fullName,

            // 登录邮箱：不能为空，必须符合标准邮箱格式
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            // 登录密码：不能为空，至少 8 位才够安全
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password
    ) {}

    // 已有用户登录时交的门禁申请表
    public record LoginRequest(
            // 账号邮箱：必填且格式合法
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            // 账号密码：必填
            @NotBlank(message = "Password is required")
            String password
    ) {}

    // 展示给前端看的员工个人名片（绝不包含密码！）
    public record UserProfile(
            // 员工唯一编号
            UUID id,
            // 所属公司编号
            UUID workspaceId,
            // 所属公司名称
            String workspaceName,
            // 员工邮箱
            String email,
            // 员工姓名
            String fullName,
            // 角色等级
            UserRole role,
            // 所属部门
            Department department,
            // 账号是否启用中
            boolean active,
            // 注册加入时间
            Instant createdAt
    ) {
        // 快捷方法：不带公司名时，把数据库里的用户对象变成名片
        public static UserProfile from(User u) {
            // 调用带公司名的版本，公司名先传 null
            return from(u, null);
        }

        // 把数据库用户对象和公司名一起组装成干净的员工名片
        public static UserProfile from(User u, String workspaceName) {
            // 逐个拷贝安全字段，顺便自动藏起敏感密码哈希
            return new UserProfile(
                    u.getId(), u.getWorkspaceId(), workspaceName, u.getEmail(), u.getFullName(),
                    u.getRole(), u.getDepartment(), u.isActive(), u.getCreatedAt()
            );
        }
    }

    // 租户公司全景卡片（带文档数、切片数和员工数统计）
    public record WorkspaceTenantSummary(
            // 公司唯一编号
            UUID id,
            // 公司名字
            String name,
            // 公司短网址代号
            String slug,
            // 套餐版本（如 ENTERPRISE）
            String plan,
            // 这家公司上传了多少份文档
            long documentCount,
            // 文档被切成了多少个知识块
            long chunkCount,
            // 这家公司有多少名员工
            long userCount,
            // 公司创建时间
            Instant createdAt
    ) {}

    // 精简版公司介绍卡片
    public record WorkspaceSummary(
            // 公司编号
            UUID id,
            // 公司名称
            String name,
            // 公司短代号
            String slug,
            // 套餐版本
            String plan,
            // 创建时间
            Instant createdAt
    ) {
        // 把数据库里的公司实体转成精简卡片
        public static WorkspaceSummary from(Workspace w) {
            // 提取基础字段拼成卡片返回
            return new WorkspaceSummary(w.getId(), w.getName(), w.getSlug(), w.getPlan(), w.getCreatedAt());
        }
    }

    // 详细版公司介绍卡片（多了成员数和文档数）
    public record WorkspaceDetail(
            // 公司编号
            UUID id,
            // 公司名称
            String name,
            // 公司短代号
            String slug,
            // 套餐版本
            String plan,
            // 员工总数
            long memberCount,
            // 文档总数
            long documentCount,
            // 创建时间
            Instant createdAt
    ) {}

    // 登录或注册成功后发给前端的“入场大礼包”
    public record AuthResponse(
            // 电子通行证（JWT 字符串）
            String accessToken,
            // 通行证类型，固定叫 Bearer
            String tokenType,
            // 通行证多少秒后过期
            long expiresIn,
            // 登录成功的员工名片
            UserProfile user,
            // 所属公司简介卡片
            WorkspaceSummary workspace
    ) {}

    // “我是谁”接口返回的个人和公司合集
    public record MeResponse(
            // 当前用户个人名片
            UserProfile user,
            // 当前所属公司简介
            WorkspaceSummary workspace
    ) {}

    // 演示样板间里的单个体验账号提示卡（空字段自动隐藏不发给前端）
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DemoAccountHint(
            // 体验账号邮箱
            String email,
            // 给访客看的角色中文说明
            String displayName,
            // 账号角色
            UserRole role,
            // 账号部门
            Department department,
            // 体验密码（关掉自动填充时这里为 null 并被自动隐藏）
            String demoPassword
    ) {}

    // 演示模式整体开关和体验账号清单
    public record DemoStatusResponse(
            // 演示体验功能有没有开启
            boolean enabled,
            // 演示公司的名称
            String workspaceName,
            // 可供一键切换体验的账号卡片列表
            List<DemoAccountHint> accounts
    ) {}

    // 管理员新增员工时提交的入职登记表
    public record CreateUserRequest(
            // 新员工邮箱：必填且格式合法
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            // 新员工姓名：必填，1 到 120 字
            @NotBlank(message = "Full name is required")
            @Size(min = 1, max = 120)
            String fullName,

            // 初始登录密码：必填，至少 8 位
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password,

            // 分配的角色（可选，不传默认普通员工）
            UserRole role,
            // 分配的部门（可选，不传默认综合部）
            Department department
    ) {}

    // 管理员修改员工资料时提交的变更单（只填要改的项即可）
    public record UpdateUserRequest(
            // 新的姓名（可选）
            @Size(min = 1, max = 120)
            String fullName,
            // 新的角色（可选）
            UserRole role,
            // 新的部门（可选）
            Department department,
            // 是否启用该账号（可选，false 表示停用）
            Boolean active
    ) {}
}
