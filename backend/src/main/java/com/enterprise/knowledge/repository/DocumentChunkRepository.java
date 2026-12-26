package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import org.springframework.data.domain.Pageable;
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
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND c.documentId = :documentId
            ORDER BY c.chunkIndex ASC
            """)
    List<ChunkLexicalProjection> findDocumentChunkProjections(
            @Param("workspaceId") UUID workspaceId,
            @Param("documentId") UUID documentId,
            Pageable pageable
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND d.status = 'READY'
              AND c.accessLevel IN :accessLevels
            """)
    List<ChunkLexicalProjection> findReadyPermittedChunkProjections(
            @Param("workspaceId") UUID workspaceId,
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND d.status = 'READY'
              AND c.accessLevel IN :accessLevels
              AND LOWER(c.category) = :categoryLower
            """)
    List<ChunkLexicalProjection> findReadyPermittedChunkProjectionsByCategory(
            @Param("workspaceId") UUID workspaceId,
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels,
            @Param("categoryLower") String categoryLower
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE d.status = 'READY'
              AND c.accessLevel IN :accessLevels
            """)
    List<ChunkLexicalProjection> findAllReadyPermittedChunkProjectionsGlobal(
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE d.status = 'READY'
              AND c.accessLevel IN :accessLevels
              AND LOWER(c.category) = :categoryLower
            """)
    List<ChunkLexicalProjection> findAllReadyPermittedChunkProjectionsGlobalByCategory(
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels,
            @Param("categoryLower") String categoryLower
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE c.workspaceId = :workspaceId
              AND d.workspaceId = :workspaceId
              AND c.id IN :ids
            """)
    List<ChunkLexicalProjection> findChunkProjectionsByIds(
            @Param("workspaceId") UUID workspaceId,
            @Param("ids") Collection<UUID> ids
    );

    @Query("""
            SELECT new com.enterprise.knowledge.repository.projection.ChunkLexicalProjection(
                c.id, c.workspaceId, w.name, c.documentId, d.title, d.fileName,
                c.accessLevel, c.category, c.pageNumber, c.sectionTitle,
                c.paragraphIndex, c.chunkIndex, c.content, c.tokenCount
            )
            FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            JOIN Workspace w ON c.workspaceId = w.id
            WHERE c.id IN :ids
            """)
    List<ChunkLexicalProjection> findChunkProjectionsByIdsGlobal(
            @Param("ids") Collection<UUID> ids
    );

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

    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            WHERE d.status = 'READY'
              AND c.accessLevel IN :accessLevels
            """)
    List<DocumentChunk> findAllReadyPermittedChunksGlobal(
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels
    );

    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            WHERE d.status = 'READY'
              AND c.accessLevel IN :accessLevels
              AND LOWER(c.category) = :categoryLower
            """)
    List<DocumentChunk> findAllReadyPermittedChunksGlobalByCategory(
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels,
            @Param("categoryLower") String categoryLower
    );

    @Modifying
    void deleteByWorkspaceIdAndDocumentId(UUID workspaceId, UUID documentId);

    long countByWorkspaceId(UUID workspaceId);
}
