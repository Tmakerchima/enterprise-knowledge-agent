package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, UUID> {
    List<DocumentChunk> findByWorkspaceIdAndDocumentIdOrderByChunkIndexAsc(UUID workspaceId, UUID documentId);

    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND d.status = 'READY'
              AND c.accessLevel IN :accessLevels
              AND (:category IS NULL OR LOWER(c.category) = LOWER(:category))
            """)
    List<DocumentChunk> findReadyPermittedChunks(
            @Param("workspaceId") UUID workspaceId,
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels,
            @Param("category") String category
    );

    @Modifying
    void deleteByWorkspaceIdAndDocumentId(UUID workspaceId, UUID documentId);

    long countByWorkspaceId(UUID workspaceId);
}
