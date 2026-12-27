// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 审批单的三种处理结果
public enum ApprovalStatus {
    // 正在排队等管理员审批
    PENDING,
    // 管理员已经点头同意执行
    APPROVED,
    // 管理员觉得不行，已拒绝这次操作
    REJECTED
}
