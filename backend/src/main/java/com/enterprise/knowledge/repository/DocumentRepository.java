// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入文档实体、权限和状态枚举、JPA 仓库和常用集合工具
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 文档档案仓库管理员，负责按公司、权限和状态查找上传的文件
public interface DocumentRepository extends JpaRepository<Document, UUID> {
    // 查出某家公司上传的全部文档，最新上传的排在最前面
    List<Document> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    // 只查某家公司里当前用户有权限看到的那些文档
    List<Document> findByWorkspaceIdAndAccessLevelInOrderByCreatedAtDesc(UUID workspaceId, Collection<DocumentAccessLevel> accessLevels);
    // 超级管理员专用：跨公司按允许的保密等级查所有文档
    List<Document> findByAccessLevelInOrderByCreatedAtDesc(Collection<DocumentAccessLevel> accessLevels);
    // 按文档编号和公司编号精准定位一份文档，防止跨公司误读
    Optional<Document> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    // 按内容哈希指纹查重，看看这家公司以前是不是传过一模一样的文件
    Optional<Document> findByWorkspaceIdAndContentHash(UUID workspaceId, String contentHash);
    // 统计某家公司一共上传了多少份文档
    long countByWorkspaceId(UUID workspaceId);
    // 统计某家公司里处于某个处理状态（如 READY 就绪）的文档有几份
    long countByWorkspaceIdAndStatus(UUID workspaceId, DocumentStatus status);
    // 统计全平台处于某个处理状态的文档总数
    long countByStatus(DocumentStatus status);
}
