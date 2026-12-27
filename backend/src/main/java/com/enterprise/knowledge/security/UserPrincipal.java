// 声明这个文件属于系统的安全权限模块
package com.enterprise.knowledge.security;

// 引入部门、文档权限等级、用户角色枚举和集合工具
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.UserRole;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

// 用户的随身身份卡（record 不可变数据盒），记录你是谁、在哪个公司和部门
public record UserPrincipal(
        // 用户的唯一身份证编号
        UUID userId,
        // 用户所在公司空间的编号
        UUID workspaceId,
        // 用户的登录邮箱
        String email,
        // 用户的真实姓名
        String fullName,
        // 用户的角色等级（普通员工/管理员/超级管理员）
        UserRole role,
        // 用户所属部门（工程/财务/人事等）
        Department department
) {
    // 判断这位用户是不是最高权限的超级管理员
    public boolean isGlobalAdmin() {
        // 角色正好等于 GLOBAL_ADMIN 就返回 true
        return role == UserRole.GLOBAL_ADMIN;
    }

    // 判断这位用户是不是管理员（普通管理员或超级管理员都算）
    public boolean isAdmin() {
        // 只要是本公司管理员或者全站超管，就返回 true
        return role == UserRole.ADMIN || role == UserRole.GLOBAL_ADMIN;
    }

    // 算出这位用户能看哪些保密等级的文档
    public Set<DocumentAccessLevel> allowedAccessLevels() {
        // 管理员拥有最高视野，所有保密等级的文档都能看
        if (isAdmin()) {
            // 返回全部文档保密等级
            return EnumSet.allOf(DocumentAccessLevel.class);
        }
        // 财务部员工除了全员公开资料，还能看财务专属机密资料
        if (department == Department.FINANCE) {
            // 返回“全员可见”和“财务部可见”两个等级
            return EnumSet.of(DocumentAccessLevel.ALL_EMPLOYEES, DocumentAccessLevel.FINANCE);
        }
        // 其他普通部门员工只能看全员公开的资料
        return EnumSet.of(DocumentAccessLevel.ALL_EMPLOYEES);
    }

    // 快速检查这位用户能不能看某一个指定保密等级的文档
    public boolean canAccess(DocumentAccessLevel level) {
        // 看看目标等级在不在他允许查看的清单里
        return allowedAccessLevels().contains(level);
    }
}
