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
            """)
    List<DocumentChunk> findReadyPermittedChunks(
            @Param("workspaceId") UUID workspaceId,
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels
    );

    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND d.status = 'READY'
              AND c.accessLevel IN :accessLevels
              AND LOWER(c.category) = :categoryLower
            """)
    List<DocumentChunk> findReadyPermittedChunksByCategory(
            @Param("workspaceId") UUID workspaceId,
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels,
            @Param("categoryLower") String categoryLower
    );

    @Modifying
    void deleteByWorkspaceIdAndDocumentId(UUID workspaceId, UUID documentId);

    long countByWorkspaceId(UUID workspaceId);
}
