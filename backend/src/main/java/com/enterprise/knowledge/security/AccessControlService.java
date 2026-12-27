// 声明这个文件属于系统的安全权限模块
package com.enterprise.knowledge.security;

// 引入异常处理、文档权限等级、Spring 安全上下文和工具类
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

// 权限保安大叔：专门检查当前用户是谁、能不能进某个房间看资料
@Component
public class AccessControlService {

    // 确认当前必须已登录，否则直接拦下来不让进
    public UserPrincipal requireCurrentUser() {
        // 从当前请求的“随身口袋”里掏出身份认证信息
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        // 如果口袋是空的，或者里面装的不是合法用户证件，就报错拦下
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            // 抛出 401 未登录错误，提示必须先出示通行证
            throw DomainExceptions.unauthorized("Authentication required");
        }
        // 验证通过，返回当前登录用户的身份卡片
        return principal;
    }

    // 检查当前用户是不是管理员，不是就拒绝操作
    public void requireAdmin(UserPrincipal principal) {
        // 如果身份卡片上没有管理员标记，直接亮红灯
        if (!principal.isAdmin()) {
            // 抛出 403 无权限错误，提示需要管理员身份
            throw DomainExceptions.forbidden("Administrator privileges are required for this action");
        }
    }

    // 检查当前用户是不是最高级的超级管理员
    public void requireGlobalAdmin(UserPrincipal principal) {
        // 如果不是全站超管，就不允许执行跨公司敏感操作
        if (!principal.isGlobalAdmin()) {
            // 抛出 403 无权限错误，提示需要超级管理员权限
            throw DomainExceptions.forbidden("Global administrator privileges are required for this action");
        }
    }

    /**
     * Resolves the effective workspace scope for read/search operations.
     * - GLOBAL_ADMIN: returns requestedWorkspaceId (or null to query across ALL workspaces).
     * - Tenant ADMIN / MEMBER: throws 403 FORBIDDEN if requestedWorkspaceId belongs to another tenant;
     *   otherwise strictly returns principal.workspaceId().
     */
    // 决定用户查资料时能看哪个公司的房间（防止偷看别家公司数据）
    public UUID resolveTargetWorkspaceScope(UserPrincipal principal, UUID requestedWorkspaceId) {
        // 如果是超级管理员，想查哪家公司（甚至全部公司）都放行
        if (principal.isGlobalAdmin()) {
            // 直接返回他指定的公司编号（为空代表看全部）
            return requestedWorkspaceId;
        }
        // 普通人如果试图指定别家公司的编号，立刻拉响警报
        if (requestedWorkspaceId != null && !requestedWorkspaceId.equals(principal.workspaceId())) {
            // 抛出 403 错误，禁止跨公司偷窥数据
            throw DomainExceptions.forbidden("Cross-tenant workspace access requires GLOBAL_ADMIN privileges");
        }
        // 普通人只能老老实实查看自己所在公司的资料
        return principal.workspaceId();
    }

    /**
     * Resolves the concrete target workspace for write operations (e.g., document upload).
     * Non-GLOBAL_ADMIN users cannot target any workspace other than their own.
     */
    // 决定用户上传或修改资料时，具体要写到哪家公司的空间里
    public UUID resolveWriteWorkspaceId(UserPrincipal principal, UUID targetWorkspaceId) {
        // 如果没指定目标公司，或者指定的本来就是自己公司，就直接用自己公司
        if (targetWorkspaceId == null || targetWorkspaceId.equals(principal.workspaceId())) {
            // 返回用户自己所属的公司编号
            return principal.workspaceId();
        }
        // 如果想往别家公司塞文件但又不是超级管理员，马上拒绝
        if (!principal.isGlobalAdmin()) {
            // 抛出 403 错误，禁止向别家公司写入内容
            throw DomainExceptions.forbidden("Uploading or writing to another tenant workspace requires GLOBAL_ADMIN privileges");
        }
        // 超级管理员可以往指定的任意公司写入资料
        return targetWorkspaceId;
    }

    // 算出用户搜索时真正允许看到的文档保密等级清单
    public Set<DocumentAccessLevel> resolveAllowedAccessLevels(UserPrincipal principal, DocumentAccessLevel requestedFilter) {
        // 先查出这位用户天生能看的所有文档保密等级
        Set<DocumentAccessLevel> allowed = principal.allowedAccessLevels();
        // 如果用户没主动挑某个保密等级，就把他能看的全部等级都给他
        if (requestedFilter == null) {
            // 返回全部允许查看的等级集合
            return allowed;
        }
        // 如果用户专门点名要看一个他没资格看的保密等级，直接拦截
        if (!allowed.contains(requestedFilter)) {
            // 抛出 403 错误，告知不能查看该保密级别
            throw DomainExceptions.forbidden("Access denied to document access level: " + requestedFilter);
        }
        // 权限足够，只返回他点名要筛选的那一个等级
        return Set.of(requestedFilter);
    }

    // 检查用户有没有资格打开指定保密等级的单个文档
    public void requireDocumentAccess(UserPrincipal principal, DocumentAccessLevel accessLevel) {
        // 如果用户对这个保密等级没有阅读资格，就拒绝打开
        if (!principal.canAccess(accessLevel)) {
            // 抛出 403 权限不足错误
            throw DomainExceptions.forbidden("Insufficient RBAC permission for access level: " + accessLevel);
        }
    }
}
