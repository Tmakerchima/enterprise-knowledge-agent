// 声明这个文件存放文档接口返回给前端的数据盒子（DTO）
package com.enterprise.knowledge.document.dto;

// 引入文档实体、切片实体、枚举、轻量查询投影和时间工具
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.time.Instant;
import java.util.UUID;

// 文档与知识切片响应卡片的收纳箱（纯工具容器类）
public final class DocumentDtos {
    // 私有构造方法：不让别人无意义地实例化这个容器类
    private DocumentDtos() {}

    // 给前端展示的一份完整文档资料卡
    public record DocumentResponse(
            // 文档唯一编号
            UUID id,
            // 所属公司空间编号
            UUID workspaceId,
            // 所属公司名称
            String workspaceName,
            // 文档标题
            String title,
            // 原始上传文件名
            String fileName,
            // 大写的文件类型（如 PDF、DOCX、MD）
            String fileType,
            // 文件大小（字节）
            long fileSizeBytes,
            // SHA-256 防重内容指纹
            String contentHash,
            // 分类标签（如 HR、FINANCE）
            String category,
            // 保密权限等级
            DocumentAccessLevel accessLevel,
            // 当前加工状态（PENDING/PARSING/CHUNKING/EMBEDDING/READY/FAILED）
            DocumentStatus status,
            // 切出来的知识切片总数
            int chunkCount,
            // 如果加工失败了，这里记录原因
            String errorMessage,
            // 上传人编号
            UUID uploadedBy,
            // 上传人真实姓名
            String uploadedByName,
            // 本次上传是不是命中了指纹秒传去重
            boolean deduplicated,
            // 文档创建时间
            Instant createdAt,
            // 文档最后更新时间
            Instant updatedAt
    ) {
        // 快捷转换方法：不传公司名时，把文档实体转成资料卡
        public static DocumentResponse from(Document doc, String uploadedByName, boolean deduplicated) {
            // 复用带公司名的完整版本，公司名传 null
            return from(doc, null, uploadedByName, deduplicated);
        }

        // 把数据库文档实体、公司名和上传人姓名拼成对外返回的资料卡
        public static DocumentResponse from(Document doc, String workspaceName, String uploadedByName, boolean deduplicated) {
            // 逐个拷贝字段并把文件后缀统一转成大写
            return new DocumentResponse(
                    doc.getId(),
                    doc.getWorkspaceId(),
                    workspaceName,
                    doc.getTitle(),
                    doc.getFileName(),
                    doc.getFileExtension().toUpperCase(),
                    doc.getFileSize(),
                    doc.getContentHash(),
                    doc.getCategory(),
                    doc.getAccessLevel(),
                    doc.getStatus(),
                    doc.getChunkCount(),
                    doc.getErrorMessage(),
                    doc.getUploadedBy(),
                    uploadedByName,
                    deduplicated,
                    doc.getCreatedAt(),
                    doc.getUpdatedAt()
            );
        }
    }

    // 给前端展示的一块文档知识切片卡
    public record DocumentChunkResponse(
            // 切片唯一编号
            UUID id,
            // 所属文档编号
            UUID documentId,
            // 所属文档标题
            String documentTitle,
            // 所属原文件名
            String fileName,
            // 第几块切片（从 0 开始）
            int chunkIndex,
            // 位于原文第几页
            int pageNumber,
            // 所在章节标题
            String sectionTitle,
            // 所在段落序号
            int paragraphIndex,
            // 切片正文内容
            String content,
            // 估算占用的 token 数量
            int tokenEstimate,
            // 保密权限等级
            DocumentAccessLevel accessLevel,
            // 文档分类标签
            String category
    ) {
        // 从完整的切片数据库实体转换成前端展示卡片
        public static DocumentChunkResponse from(DocumentChunk c, String documentTitle, String fileName) {
            // 逐个取出切片信息组装返回
            return new DocumentChunkResponse(
                    c.getId(),
                    c.getDocumentId(),
                    documentTitle,
                    fileName,
                    c.getChunkIndex(),
                    c.getPageNumber(),
                    c.getSectionTitle(),
                    c.getParagraphIndex(),
                    c.getContent(),
                    c.getTokenCount(),
                    c.getAccessLevel(),
                    c.getCategory()
            );
        }

        // 从不带大向量的轻量查询投影直接转换成前端展示卡片（省内存、速度快）
        public static DocumentChunkResponse fromProjection(ChunkLexicalProjection p) {
            // 直接把投影字段装进响应卡片返回
            return new DocumentChunkResponse(
                    p.id(),
                    p.documentId(),
                    p.documentTitle(),
                    p.fileName(),
                    p.chunkIndex(),
                    p.pageNumber(),
                    p.sectionTitle(),
                    p.paragraphIndex(),
                    p.content(),
                    p.tokenCount(),
                    p.accessLevel(),
                    p.category()
            );
        }
    }
}
