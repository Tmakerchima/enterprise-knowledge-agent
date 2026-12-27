// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入文档碎片实体、权限枚举、轻量投影对象和 JPA 查询工具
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

// 文档知识碎片仓库，负责搜索、按权限过滤以及清理文档切出来的片段
public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, UUID> {
    // 按顺序查出某一份文档切出来的所有完整碎片（含向量数据）
    List<DocumentChunk> findByWorkspaceIdAndDocumentIdOrderByChunkIndexAsc(UUID workspaceId, UUID documentId);

    // 分页查某份文档的碎片轻量视图，只拿文字和元信息不拿庞大的向量数组省内存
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

    // 查本公司已就绪且用户有权看的碎片文字，跳过向量数组给关键词检索省内存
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

    // 在上面轻量查询的基础上，再加一层文档分类筛选（忽略大小写）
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

    // 超级管理员跨公司搜全部已就绪且有权限的轻量碎片，同样不拉取向量数组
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

    // 超级管理员跨公司按指定分类筛选轻量碎片，用于全局关键词检索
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

    // 根据一批命中的碎片编号，一次性补齐本公司内这些碎片的文字和出处详情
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

    // 超级管理员按一批碎片编号跨公司补齐对应的文字和出处详情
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

    // 查本公司已就绪且有权看的完整碎片实体（包含向量，供内存兜底算相似度）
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

    // 按指定分类查本公司已就绪且有权看的完整碎片实体（包含向量）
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

    // 超级管理员跨公司查全部已就绪且有权看的完整碎片实体（包含向量）
    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN Document d ON c.documentId = d.id
            WHERE d.status = 'READY'
              AND c.accessLevel IN :accessLevels
            """)
    List<DocumentChunk> findAllReadyPermittedChunksGlobal(
            @Param("accessLevels") Collection<DocumentAccessLevel> accessLevels
    );

    // 超级管理员跨公司按分类查已就绪且有权看的完整碎片实体（包含向量）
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

    // 标记这是改库操作：删文档或重新切片时，先清空旧的全部碎片
    @Modifying
    void deleteByWorkspaceIdAndDocumentId(UUID workspaceId, UUID documentId);

    // 统计某家公司的知识库里一共存了多少块知识碎片
    long countByWorkspaceId(UUID workspaceId);
}
