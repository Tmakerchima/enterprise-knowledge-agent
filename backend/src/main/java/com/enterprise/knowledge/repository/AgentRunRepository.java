package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.AgentRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentRunRepository extends JpaRepository<AgentRun, UUID> {
    List<AgentRun> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    List<AgentRun> findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(UUID workspaceId, UUID userId, Pageable pageable);
    List<AgentRun> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Optional<AgentRun> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    Optional<AgentRun> findByWorkspaceIdAndUserIdAndIdempotencyKey(UUID workspaceId, UUID userId, String idempotencyKey);
    long countByWorkspaceId(UUID workspaceId);
}
