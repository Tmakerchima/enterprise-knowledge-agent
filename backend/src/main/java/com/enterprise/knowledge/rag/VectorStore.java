package com.enterprise.knowledge.rag;

// 引入文档切片实体、权限级别枚举和轻量化切片查询视图
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.List;
import java.util.Set;
import java.util.UUID;

// 向量仓库统一接口：不管是 PostgreSQL 原生 pgvector 还是内存余弦计算版，都必须遵守这套查存规范
public interface VectorStore {

    // 向量搜索单条命中记录：包含切片 ID、切片元信息以及余弦相似度得分
    record ScoredChunk(UUID chunkId, ChunkLexicalProjection chunk, double similarity) {}

    // 汇报当前生效的是哪种向量引擎（"pgvector" 或 "jdbc"）
    String mode();

    // 把一批文档切片和它们算好的数字向量一起存进向量库建立索引
    void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings);

    // 按租户隔离、权限集合和分类过滤，找出和提问向量方向最相近的前 topK 条知识切片
    List<ScoredChunk> searchSimilar(UUID workspaceId,
                                    Set<DocumentAccessLevel> allowedAccessLevels,
                                    String category,
                                    double[] queryVector,
                                    int topK);

    // 当一篇文档被删除时，同步把它在向量库里的全部旧向量清干净
    void deleteByDocument(UUID workspaceId, UUID documentId);
}