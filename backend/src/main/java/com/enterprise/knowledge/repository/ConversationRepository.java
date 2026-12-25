package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    List<Conversation> findByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(UUID workspaceId, UUID userId);
    List<Conversation> findByWorkspaceIdOrderByUpdatedAtDesc(UUID workspaceId);
    Optional<Conversation> findByIdAndWorkspaceIdAndUserId(UUID id, UUID workspaceId, UUID userId);
    Optional<Conversation> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    long countByWorkspaceId(UUID workspaceId);
}
