package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {
    List<Document> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    List<Document> findByWorkspaceIdAndAccessLevelInOrderByCreatedAtDesc(UUID workspaceId, Collection<DocumentAccessLevel> accessLevels);
    List<Document> findByAccessLevelInOrderByCreatedAtDesc(Collection<DocumentAccessLevel> accessLevels);
    Optional<Document> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    Optional<Document> findByWorkspaceIdAndContentHash(UUID workspaceId, String contentHash);
    long countByWorkspaceId(UUID workspaceId);
    long countByWorkspaceIdAndStatus(UUID workspaceId, DocumentStatus status);
    long countByStatus(DocumentStatus status);
}
