package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    List<Message> findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(UUID workspaceId, UUID conversationId);
    long countByWorkspaceIdAndConversationId(UUID workspaceId, UUID conversationId);
    void deleteByWorkspaceIdAndConversationId(UUID workspaceId, UUID conversationId);
}
