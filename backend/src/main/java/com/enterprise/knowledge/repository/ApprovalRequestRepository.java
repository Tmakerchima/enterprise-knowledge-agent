// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入审批单实体、审批状态枚举、JPA 仓库和常用集合工具
import com.enterprise.knowledge.domain.entity.ApprovalRequest;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 审批单仓库管理员，负责查待审批、已通过和已拒绝的各类申请单
public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, UUID> {
    // 按时间倒序查出某家公司的全部审批单
    List<ApprovalRequest> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    // 按状态筛选某家公司的审批单（比如只看待审批的），最新的排前面
    List<ApprovalRequest> findByWorkspaceIdAndStatusOrderByCreatedAtDesc(UUID workspaceId, ApprovalStatus status);
    // 超级管理员专用：按时间倒序查看全平台所有公司的审批单
    List<ApprovalRequest> findAllByOrderByCreatedAtDesc();
    // 超级管理员专用：按指定状态查看全平台所有公司的审批单
    List<ApprovalRequest> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);
    // 查出本公司里某位员工自己提交过的全部审批单
    List<ApprovalRequest> findByWorkspaceIdAndRequestedByOrderByCreatedAtDesc(UUID workspaceId, UUID requestedBy);
    // 按状态筛选某位员工自己提交过的审批单
    List<ApprovalRequest> findByWorkspaceIdAndRequestedByAndStatusOrderByCreatedAtDesc(UUID workspaceId, UUID requestedBy, ApprovalStatus status);
    // 按审批单号和公司编号精准查询，防止跨公司越权审批
    Optional<ApprovalRequest> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    // 根据暂停中的 AI 任务编号，反查它对应的那张审批单
    Optional<ApprovalRequest> findByWorkspaceIdAndAgentRunId(UUID workspaceId, UUID agentRunId);
    // 统计某家公司处于某个状态（如待审批）的单子有几张
    long countByWorkspaceIdAndStatus(UUID workspaceId, ApprovalStatus status);
    // 统计全平台处于某个状态的审批单总共有几张
    long countByStatus(ApprovalStatus status);
}
