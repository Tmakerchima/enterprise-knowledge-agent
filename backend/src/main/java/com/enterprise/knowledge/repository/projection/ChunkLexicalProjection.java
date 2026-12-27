// 这个文件放在查询投影文件夹里，专门放“瘦身版”的查询结果卡片
package com.enterprise.knowledge.repository.projection;

// 引入文档保密等级枚举和唯一编号工具
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;

import java.util.UUID;

/**
 * Lightweight chunk projection excluding embedding_json and metadata_json to minimize
 * JVM heap pressure when operating at 2,500-10,000+ chunks in constrained containers.
 */
// 轻量级碎片文字卡片：特意去掉超占内存的向量数组，只带文字和出处信息，帮服务器省内存
public record ChunkLexicalProjection(
        // 这块知识碎片的唯一编号
        UUID id,
        // 碎片所属公司的空间编号
        UUID workspaceId,
        // 碎片所属公司的展示名称
        String workspaceName,
        // 这块碎片来自哪一份原始文档的编号
        UUID documentId,
        // 原始文档的标题
        String documentTitle,
        // 原始上传的文件名
        String fileName,
        // 碎片的保密权限等级
        DocumentAccessLevel accessLevel,
        // 碎片的文档分类标签
        String category,
        // 这段文字在原文档的第几页
        int pageNumber,
        // 这段文字所在的小节标题
        String sectionTitle,
        // 这段文字在当前页的第几个段落
        int paragraphIndex,
        // 这块碎片在整份文档里的顺序号
        int chunkIndex,
        // 这块碎片里真正的正文文字
        String content,
        // 这段正文大概占了多少个 Token
        int tokenCount
) {}
