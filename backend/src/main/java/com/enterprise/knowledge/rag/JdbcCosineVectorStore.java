package com.enterprise.knowledge.rag;

// 引入向量数学工具、切片实体、权限枚举、数据仓库和轻量级投影接口
import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Exact cosine similarity VectorStore backed by relational document_chunks.embedding_json.
 * Works identically on standard PostgreSQL (without pgvector extension) and H2.
 * Supports null workspaceId ONLY when invoked for GLOBAL_ADMIN cross-tenant queries.
 */
// 通用 JDBC 精确余弦相似度向量库：把向量以 JSON 存在普通关系表里，在没装 pgvector 的 PG 和 H2 测试库上都能精准工作
public class JdbcCosineVectorStore implements VectorStore {

    // 每批写入数据库的切片数量上限，分批提交更稳更省内存
    private static final int INDEX_BATCH_SIZE = 100;

    // 用来读写 document_chunks 表的 JPA 仓库
    private final DocumentChunkRepository chunkRepository;

    // 构造函数：注入切片数据库仓库
    public JdbcCosineVectorStore(DocumentChunkRepository chunkRepository) {
        // 保存切片仓库引用
        this.chunkRepository = chunkRepository;
    }

    // 声明自己的运行模式是 "jdbc"
    @Override
    public String mode() {
        // 返回 jdbc 模式标识
        return "jdbc";
    }

    // 把一批切片的数字向量序列化成 JSON 文本并分批落盘刷新到数据库
    @Override
    public void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings) {
        // 以切片数和向量数里较小的那个为准，避免越界
        int total = Math.min(chunks.size(), embeddings.size());
        // 按每 100 条为一批循环写入
        for (int start = 0; start < total; start += INDEX_BATCH_SIZE) {
            // 算出这一批的结束下标
            int end = Math.min(total, start + INDEX_BATCH_SIZE);
            // 准备当前批次要保存的切片列表
            List<DocumentChunk> batch = new ArrayList<>(end - start);
            // 逐条给切片填好向量 JSON 字符串和维度数
            for (int i = start; i < end; i++) {
                // 取出第 i 个切片实体
                DocumentChunk chunk = chunks.get(i);
                // 取出对应的数字向量
                double[] vec = embeddings.get(i);
                // 把向量数组转成 JSON 数组字符串存入字段
                chunk.setEmbeddingJson(VectorMathUtils.toJsonArray(vec));
                // 记录向量维度（例如 384 或 1536）
                chunk.setEmbeddingDimensions(vec.length);
                // 加入待保存批次
                batch.add(chunk);
            }
            // 立刻把这一批落库并刷新，确保紧跟其后的原生 SQL 也能马上看见最新数据
            chunkRepository.saveAllAndFlush(batch);
        }
    }

    // 在内存里逐条计算查询向量和已授权切片向量的精确余弦相似度，选出最像的前 topK 条
    @Override
    public List<ScoredChunk> searchSimilar(UUID workspaceId,
                                           Set<DocumentAccessLevel> allowedAccessLevels,
                                           String category,
                                           double[] queryVector,
                                           int topK) {
        // 如果没有任何允许的权限级别，或者查询向量为空，直接返回空结果
        if (allowedAccessLevels == null || allowedAccessLevels.isEmpty() || queryVector == null || queryVector.length == 0) {
            // 返回空列表
            return List.of();
        }
        // 把分类过滤词清理干净（空白一律当 null 处理）
        String normalizedCategory = normalizeCategory(category);
        // 准备接收从数据库按租户和权限初筛出来的候选切片
        List<DocumentChunk> candidates;
        // workspaceId 为 null 表示全球管理员查跨企业全库，否则严格只查指定公司空间
        if (workspaceId == null) {
            // 按是否带分类筛选调用对应的跨租户查询方法
            candidates = normalizedCategory == null
                    ? chunkRepository.findAllReadyPermittedChunksGlobal(allowedAccessLevels)
                    : chunkRepository.findAllReadyPermittedChunksGlobalByCategory(
                            allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        } else {
            // 按是否带分类筛选调用单公司租户隔离查询方法
            candidates = normalizedCategory == null
                    ? chunkRepository.findReadyPermittedChunks(workspaceId, allowedAccessLevels)
                    : chunkRepository.findReadyPermittedChunksByCategory(
                            workspaceId, allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        }

        // 准备列表记录每条候选切片的 ID 和相似度分值
        List<Map.Entry<UUID, Double>> scored = new ArrayList<>(candidates.size());
        // 逐条解析切片向量并与提问向量算余弦夹角
        for (DocumentChunk chunk : candidates) {
            // 把数据库里的 JSON 文本还原成浮点数组
            double[] chunkVec = VectorMathUtils.parseVectorJson(chunk.getEmbeddingJson());
            // 如果维度对不上（例如换过模型），安全跳过防止算错
            if (chunkVec.length != queryVector.length) {
                // 跳过维度不匹配的切片
                continue;
            }
            // 计算两个向量之间的余弦相似度（越接近 1 意思越像）
            double sim = VectorMathUtils.cosineSimilarity(queryVector, chunkVec);
            // 记录（切片 ID -> 相似度）
            scored.add(Map.entry(chunk.getId(), sim));
        }
        // 按相似度从高到低排好队
        scored.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        // 只截取排在最前面的 topK 条
        List<Map.Entry<UUID, Double>> top = scored.stream().limit(Math.max(1, topK)).toList();
        // 如果一条都没命中直接返回空表
        if (top.isEmpty()) {
            // 返回空列表
            return List.of();
        }

        // 取出前 topK 条的切片 ID，统一查回带文档标题和公司名的轻量投影视图
        List<UUID> ids = top.stream().map(Map.Entry::getKey).toList();
        // 按全球或单租户范围批量水合切片详情
        List<ChunkLexicalProjection> hydrated = (workspaceId == null)
                ? chunkRepository.findChunkProjectionsByIdsGlobal(ids)
                : chunkRepository.findChunkProjectionsByIds(workspaceId, ids);
        // 建成 ID -> 投影对象的快速查找字典
        Map<UUID, ChunkLexicalProjection> byId = hydrated.stream()
                .collect(Collectors.toMap(ChunkLexicalProjection::id, p -> p, (a, b) -> a));

        // 按刚才排好的相似度先后顺序，把每条结果组装成 ScoredChunk 返回
        List<ScoredChunk> results = new ArrayList<>(top.size());
        // 遍历前 topK 命中项
        for (var entry : top) {
            // 从字典找出对应的切片详情
            ChunkLexicalProjection proj = byId.get(entry.getKey());
            // 找到就打包进结果列表
            if (proj != null) {
                // 加入带相似度分数的结果项
                results.add(new ScoredChunk(proj.id(), proj, entry.getValue()));
            }
        }
        // 返回排序好的向量检索结果
        return results;
    }

    // 删除文档时的回调：因为向量就存在 document_chunks 表里，随切片删除自动清理，无需额外动作
    @Override
    public void deleteByDocument(UUID workspaceId, UUID documentId) {
        // 切片记录已由 DocumentChunkRepository 统一删除，这里直接留空即可
    }

    // 规整分类过滤参数：空白字符串统一转成 null
    private String normalizeCategory(String category) {
        // 为空或全空格返回 null，否则去掉首尾空白
        return (category == null || category.isBlank()) ? null : category.trim();
    }
}