// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 用户的权限角色，从最大boss到普通成员
public enum UserRole {
    // 全局超级管理员，能管理平台上的所有公司空间
    GLOBAL_ADMIN,
    // 本公司管理员，能管理自己工作空间里的文档、成员和审批
    ADMIN,
    // 普通员工成员，可以正常提问和查看有权限的资料
    MEMBER
}
