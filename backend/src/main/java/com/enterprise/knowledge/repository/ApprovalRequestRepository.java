package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.ApprovalRequest;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, UUID> {
    List<ApprovalRequest> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    List<ApprovalRequest> findByWorkspaceIdAndStatusOrderByCreatedAtDesc(UUID workspaceId, ApprovalStatus status);
    List<ApprovalRequest> findAllByOrderByCreatedAtDesc();
    List<ApprovalRequest> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);
    List<ApprovalRequest> findByWorkspaceIdAndRequestedByOrderByCreatedAtDesc(UUID workspaceId, UUID requestedBy);
    List<ApprovalRequest> findByWorkspaceIdAndRequestedByAndStatusOrderByCreatedAtDesc(UUID workspaceId, UUID requestedBy, ApprovalStatus status);
    Optional<ApprovalRequest> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    Optional<ApprovalRequest> findByWorkspaceIdAndAgentRunId(UUID workspaceId, UUID agentRunId);
    long countByWorkspaceIdAndStatus(UUID workspaceId, ApprovalStatus status);
    long countByStatus(ApprovalStatus status);
}
