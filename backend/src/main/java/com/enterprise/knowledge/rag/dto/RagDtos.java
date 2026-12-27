package com.enterprise.knowledge.rag.dto;

// 引入权限级别、检索模式枚举以及参数校验注解和常用集合类型
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.UUID;

// 知识检索（RAG）数据传输包裹集合：定义搜索请求、命中片段、搜索响应和引用卡片的格式
public final class RagDtos {
    // 私有构造函数，防止外面不小心实例化这个工具容器类
    private RagDtos() {}

    // 知识库搜索请求包：告诉后端要搜什么词、用哪种检索方式、要几条结果以及过滤条件
    public record KnowledgeSearchRequest(
            // 搜索问题正文（不能为空白）
            @NotBlank(message = "Query must not be blank")
            String query,
            // 检索模式：混合 HYBRID、纯向量 VECTOR 或纯关键词 KEYWORD
            RetrievalMode mode,
            // 最多返回几条结果（限制在 1 到 20 条之间）
            @Min(value = 1, message = "topK must be at least 1")
            @Max(value = 20, message = "topK must be at most 20")
            Integer topK,
            // 可选的文档分类过滤条件（如 HR、FINANCE）
            String category,
            // 可选的文档权限级别过滤条件
            DocumentAccessLevel accessLevel,
            // 可选的目标公司空间 ID（仅全球管理员跨企业检索时生效）
            UUID workspaceId
    ) {}

    // 单条命中的知识切片详情：带着原文出处和向量/关键词/RRF/最终综合四项打分
    public record RetrievedChunkDto(
            // 这块知识切片的唯一编号
            UUID chunkId,
            // 所属完整文档的唯一编号
            UUID documentId,
            // 所属公司工作空间的编号
            UUID workspaceId,
            // 所属公司工作空间的名字
            String workspaceName,
            // 这篇文档的标题
            String documentTitle,
            // 上传时的原始文件名
            String fileName,
            // 这篇文档的访问权限级别
            DocumentAccessLevel accessLevel,
            // 这篇文档的分类标签
            String category,
            // 原文所在的页码
            int pageNumber,
            // 原文所在的小节标题
            String sectionTitle,
            // 原文所在的段落序号
            int paragraphIndex,
            // 这块切片在文档里的顺位号
            int chunkIndex,
            // 这块知识切片的完整原文内容
            String content,
            // 截取出来的简短预览摘要
            String snippet,
            // 向量语义相似度得分
            double vectorScore,
            // 关键词词频匹配得分
            double keywordScore,
            // RRF 倒数排名融合得分
            double rrfScore,
            // 重排器最终评定的综合得分
            double finalScore
    ) {}

    // 知识库搜索完整响应包：返回原问题、模式、耗时、命中总数和排序好的切片列表
    public record KnowledgeSearchResponse(
            // 本次搜索的原始提问
            String query,
            // 实际执行的检索模式
            RetrievalMode mode,
            // 整个检索过程花费的毫秒数
            long latencyMs,
            // 一共命中返回了多少条切片
            int totalHits,
            // 按相关度从高到低排好序的命中切片列表
            List<RetrievedChunkDto> results
    ) {}

    // 回答里 [1]、[2] 引用角标对应的出处名片，方便前端点开核对原文
    public record CitationDto(
            // 引用编号（从 1 开始，对应回答里的 [1]）
            int index,
            // 引用的知识切片 ID
            UUID chunkId,
            // 所属文档 ID
            UUID documentId,
            // 所属公司工作空间 ID
            UUID workspaceId,
            // 所属公司名称
            String workspaceName,
            // 文档标题
            String documentTitle,
            // 原始文件名
            String fileName,
            // 所在页码
            int pageNumber,
            // 所在章节标题
            String sectionTitle,
            // 供用户快速核对的原文摘录片段
            String snippet,
            // 这条引用的相关度综合得分
            double score,
            // 这条资料的访问权限级别
            DocumentAccessLevel accessLevel
    ) {}
}