// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 公司里的部门分类，给文档和工具贴上部门标签
public enum Department {
    // 通用综合部门，适合全公司共享的资料
    GENERAL,
    // 财务部，管钱、报销和预算
    FINANCE,
    // 人力资源部，管招聘、请假和员工福利
    HR,
    // 法务部，管合同和法律合规
    LEGAL,
    // 客户支持部，管售后和工单解答
    SUPPORT,
    // 研发工程部，管代码和技术架构
    ENGINEERING
}
