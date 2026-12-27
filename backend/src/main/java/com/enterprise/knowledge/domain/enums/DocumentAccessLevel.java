// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 文档的保密等级，决定哪些员工能看到这份资料
public enum DocumentAccessLevel {
    // 全员可见，公司里任何人都能查到
    ALL_EMPLOYEES,
    // 财务专属，只有财务相关或高权限人员才能看
    FINANCE,
    // 仅限管理员，普通员工一律看不到
    ADMIN_ONLY
}
