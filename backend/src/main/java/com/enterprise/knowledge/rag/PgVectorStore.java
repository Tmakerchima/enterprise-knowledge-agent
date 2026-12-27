package com.enterprise.knowledge.rag;

// 引入向量数学工具、切片实体、权限枚举、数据仓库、轻量投影视图以及 Spring JDBC 工具
import com.enterprise.knowledge.common.util.VectorMathUtils;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Native PostgreSQL pgvector implementation using cosine distance (<=>) operator
 * with strict workspace_id + RBAC access_level SQL filtering (or global cross-tenant
 * mode when workspaceId == null for GLOBAL_ADMIN), batched vector updates,
 * and zero embedding_json heap loading during search.
 */
// 原生 PostgreSQL pgvector 向量引擎：直接在数据库里用 <=> 运算符极速算余弦距离，不把大向量拖进 Java 内存
public class PgVectorStore implements VectorStore {

    // 日志记录器，用于汇报扩展初始化、向量回填和异常降级信息
    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);
    // 批量更新 pgvector 原生列时每批提交 100 条
    private static final int VECTOR_UPDATE_BATCH_SIZE = 100;
    // 把向量字符串转换成 PostgreSQL vector 类型并按切片 ID 和公司空间精准更新的 SQL
    private static final String UPDATE_VECTOR_SQL =
            "UPDATE document_chunks SET embedding_vector = CAST(? AS vector) WHERE id = ? AND workspace_id = ?";

    // Spring JDBC 执行器，专门跑原生 pgvector SQL 语句
    private final JdbcTemplate jdbcTemplate;
    // 切片仓库，用来批量查回命中切片的标题和正文详情
    private final DocumentChunkRepository chunkRepository;
    // 备用的 JDBC 余弦向量库，既负责双写 JSON 备份，也在极端故障时兜底
    private final JdbcCosineVectorStore fallbackStore;

    // 构造函数：注入 JDBC 模板、切片仓库和备用余弦存储
    public PgVectorStore(JdbcTemplate jdbcTemplate,
                         DocumentChunkRepository chunkRepository,
                         JdbcCosineVectorStore fallbackStore) {
        // 保存 JDBC 模板引用
        this.jdbcTemplate = jdbcTemplate;
        // 保存切片仓库引用
        this.chunkRepository = chunkRepository;
        // 保存兜底存储引用
        this.fallbackStore = fallbackStore;
    }

    // 声明自己的运行模式是原生 "pgvector"
    @Override
    public String mode() {
        // 返回 pgvector 模式标识
        return "pgvector";
    }

    // 启动自检：开启 pgvector 插件、补齐原生 vector 列，并把历史上还没同步的 JSON 向量自动回填进去
    public void initializeExtensionAndColumn() {
        // 确保数据库已经启用 vector 扩展
        jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
        // 确保切片表上存在原生的 embedding_vector 列
        jdbcTemplate.execute("ALTER TABLE document_chunks ADD COLUMN IF NOT EXISTS embedding_vector vector");
        // 把只有 embedding_json 但原生向量列还是空的老切片一次性全部回填补齐
        int backfilled = jdbcTemplate.update(
                "UPDATE document_chunks SET embedding_vector = CAST(embedding_json AS vector) "
                        + "WHERE embedding_vector IS NULL AND embedding_json IS NOT NULL AND embedding_json LIKE '[%]'");
        // 打印初始化完成和回填条数日志
        log.info("pgvector extension and document_chunks.embedding_vector column verified (backfilled {} chunks)", backfilled);
    }

    // 把一批新切片的向量先落盘 JSON 备份，再批量写入 PostgreSQL 原生 vector 列
    @Override
    public void indexChunks(List<DocumentChunk> chunks, List<double[]> embeddings) {
        // 第一步：通过备用库把切片和 embedding_json 刷新落盘，确保行记录已真实存在
        fallbackStore.indexChunks(chunks, embeddings);

        // 第二步：把数字向量按每批 100 条写入 pgvector 原生列
        int total = Math.min(chunks.size(), embeddings.size());
        // 分批组装参数并发起 JDBC 批量更新
        for (int start = 0; start < total; start += VECTOR_UPDATE_BATCH_SIZE) {
            // 计算当前批的结束下标
            int end = Math.min(total, start + VECTOR_UPDATE_BATCH_SIZE);
            // 准备当前批的 SQL 参数数组列表
            List<Object[]> batchArgs = new ArrayList<>(end - start);
            // 逐条把 double[] 转成 pgvector 字面量 "[0.1,0.2,...]"
            for (int i = start; i < end; i++) {
                // 取出第 i 条切片
                DocumentChunk chunk = chunks.get(i);
                // 格式化成 PostgreSQL vector 接受的方括号字面量
                String vecLiteral = VectorMathUtils.toPgVectorLiteral(embeddings.get(i));
                // 按 SQL 问号顺序装入（向量文本、切片 ID、租户 ID）
                batchArgs.add(new Object[]{vecLiteral, chunk.getId(), chunk.getWorkspaceId()});
            }
            // 执行批量原生更新并拿回每条语句影响的行数
            int[] counts = jdbcTemplate.batchUpdate(UPDATE_VECTOR_SQL, batchArgs);
            // 统计有没有意外没更新到行的异常条目
            int missed = 0;
            // 遍历每条更新结果
            for (int c : counts) {
                // 影响 0 行说明没匹配到目标切片
                if (c == 0) {
                    // 漏更计数加 1
                    missed++;
                }
            }
            // 如果出现漏更新就打一条告警日志方便排查
            if (missed > 0) {
                // 记录漏更新条数警告
                log.warn("PgVectorStore batchUpdate affected 0 rows for {} of {} chunks", missed, batchArgs.size());
            }
        }
    }

    // 用 PostgreSQL 原生 <=> 余弦距离运算符做数据库级极速检索，带严格的租户和权限 SQL 过滤
    @Override
    public List<ScoredChunk> searchSimilar(UUID workspaceId,
                                           Set<DocumentAccessLevel> allowedAccessLevels,
                                           String category,
                                           double[] queryVector,
                                           int topK) {
        // 没有权限或查询向量为空时直接返回空列表
        if (allowedAccessLevels == null || allowedAccessLevels.isEmpty() || queryVector == null || queryVector.length == 0) {
            // 返回空列表
            return List.of();
        }
        // 执行原生 pgvector 查询，遇到任何意外自动平滑退回精确 JDBC 计算
        try {
            // 把提问向量格式化成 pgvector 能看懂的字符串
            String vecLiteral = VectorMathUtils.toPgVectorLiteral(queryVector);
            // 把允许访问的权限枚举转换成字符串列表
            List<String> levels = allowedAccessLevels.stream().map(Enum::name).toList();
            // 按权限个数拼出 SQL 的 IN (?,?,?) 占位符
            String placeholders = String.join(",", Collections.nCopies(levels.size(), "?"));
            // 判断是否需要额外按文档分类过滤
            boolean hasCategory = category != null && !category.isBlank();

            // 拼装原生 pgvector 余弦相似度查询 SQL（1.0 - 余弦距离 = 余弦相似度）
            StringBuilder sql = new StringBuilder("""
                    SELECT c.id::text AS id, (1.0 - (c.embedding_vector <=> CAST(? AS vector))) AS similarity
                    FROM document_chunks c
                    JOIN documents d ON c.document_id = d.id
                    WHERE d.status = 'READY'
                      AND c.embedding_vector IS NOT NULL
                      AND c.embedding_dimensions = ?
                      AND c.access_level IN (""").append(placeholders).append(")");

            // 按 SQL 里的问号顺序依次填入安全参数（杜绝 SQL 注入）
            List<Object> params = new ArrayList<>();
            // 第一个问号：用来算相似度的提问向量
            params.add(vecLiteral);
            // 第二个问号：严格匹配相同维度的向量
            params.add(queryVector.length);
            // 接下来的问号：允许访问的文档密级列表
            params.addAll(levels);

            // 非全球管理员模式下，强制锁死切片和文档都必须属于当前公司空间
            if (workspaceId != null) {
                // 追加双表租户隔离过滤条件
                sql.append(" AND c.workspace_id = ? AND d.workspace_id = ?");
                // 绑定切片表的租户 ID
                params.add(workspaceId);
                // 绑定文档表的租户 ID
                params.add(workspaceId);
            }

            // 如果传了分类标签，就追加不区分大小写的分类过滤条件
            if (hasCategory) {
                // 追加分类过滤 SQL
                sql.append(" AND LOWER(c.category) = ?");
                // 绑定小写化后的分类参数
                params.add(category.trim().toLowerCase(Locale.ROOT));
            }
            // 按余弦距离从小到大排序（距离越小越像），只取最接近的 topK 条
            sql.append(" ORDER BY c.embedding_vector <=> CAST(? AS vector) ASC LIMIT ?");
            // 绑定排序用的提问向量
            params.add(vecLiteral);
            // 绑定返回条数上限（至少 1 条）
            params.add(Math.max(1, topK));

            // 执行原生 SQL，拿到排好序的 (切片 ID, 相似度) 列表
            List<Map.Entry<UUID, Double>> ranked = jdbcTemplate.query(sql.toString(), (rs, rowNum) ->
                    Map.entry(UUID.fromString(rs.getString("id")), rs.getDouble("similarity")), params.toArray());

            // 如果数据库一条都没搜到直接返回空列表
            if (ranked.isEmpty()) {
                // 返回空列表
                return List.of();
            }

            // 收集命中的切片 ID，去查回轻量的文字和来源投影（完全不查大体积的 embedding_json）
            List<UUID> ids = ranked.stream().map(Map.Entry::getKey).toList();
            // 根据是否全球模式选择对应的批量水合查询
            List<ChunkLexicalProjection> hydrated = (workspaceId == null)
                    ? chunkRepository.findChunkProjectionsByIdsGlobal(ids)
                    : chunkRepository.findChunkProjectionsByIds(workspaceId, ids);
            // 建成 ID -> 投影详情字典方便按原顺序组装
            Map<UUID, ChunkLexicalProjection> byId = hydrated.stream()
                    .collect(Collectors.toMap(ChunkLexicalProjection::id, p -> p, (a, b) -> a));

            // 按数据库排好的名次顺序组装最终返回结果
            List<ScoredChunk> results = new ArrayList<>(ranked.size());
            // 遍历每个命中名次
            for (var entry : ranked) {
                // 取出切片文字与元数据
                ChunkLexicalProjection proj = byId.get(entry.getKey());
                // 找到对应切片就装进结果列表
                if (proj != null) {
                    // 打包切片和相似度分数
                    results.add(new ScoredChunk(proj.id(), proj, entry.getValue()));
                }
            }
            // 返回原生 pgvector 检索结果
            return results;
        } catch (Exception ex) {
            // 原生 SQL 万一报错（如扩展异常），记警告并自动退回 JDBC 精确余弦检索保证业务不中断
            log.warn("PgVectorStore query failed ({}), falling back to exact JDBC cosine similarity", ex.getMessage());
            // 调用备用引擎返回结果
            return fallbackStore.searchSimilar(workspaceId, allowedAccessLevels, category, queryVector, topK);
        }
    }

    // 删除文档时的回调：数据库删切片行时原生列也会一起被删掉，无需额外操作
    @Override
    public void deleteByDocument(UUID workspaceId, UUID documentId) {
        // 切片行已由 DocumentChunkRepository 统一删除
    }
}