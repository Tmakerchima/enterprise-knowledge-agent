// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入搜索模式枚举、JPA 数据库映射标签、时间点和唯一编号工具
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 retrieval_logs 表，专门记录每次去知识库翻书找资料的成绩单
@Table(name = "retrieval_logs")
public class RetrievalLog {

    // 这条搜索日志的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间的编号
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 发起这次资料搜索的用户编号
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // 如果是在聊天中触发的搜索，记下对应的会话编号
    @Column(name = "conversation_id")
    private UUID conversationId;

    // 当时拿去搜知识库的问题文字
    @Column(name = "query_text", nullable = false, columnDefinition = "TEXT")
    private String queryText;

    // 这次用的是哪种搜索模式：混合、纯向量还是纯关键词
    @Enumerated(EnumType.STRING)
    @Column(name = "retrieval_mode", nullable = false, length = 30)
    private RetrievalMode retrievalMode;

    // 如果限定了只搜某个分类（比如只搜财务资料），记在这里
    @Column(name = "category_filter", length = 100)
    private String categoryFilter;

    // 计划最多捞回前几条最相关的资料（Top K）
    @Column(name = "top_k", nullable = false)
    private int topK;

    // 实际搜出来并返回的资料条数
    @Column(name = "result_count", nullable = false)
    private int resultCount;

    // 搜到的结果里最高相关度得分是多少
    @Column(name = "top_score", nullable = false)
    private double topScore;

    // 搜出来的资料够不够用来做有理有据的回答
    @Column(nullable = false)
    private boolean grounded = true;

    // 这次搜索一共花了多少毫秒
    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    // 搜出来的那几个文档碎片编号列表（JSON 格式）
    @Column(name = "retrieved_chunk_ids_json", columnDefinition = "TEXT")
    private String retrievedChunkIdsJson;

    // 这次搜索发生的时间点
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 首次存库前自动补全编号和时间戳
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 没填时间就设为当前时刻
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取搜索日志编号
    public UUID getId() { return id; }
    // 设置搜索日志编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取发起搜索的用户编号
    public UUID getUserId() { return userId; }
    // 设置发起搜索的用户编号
    public void setUserId(UUID userId) { this.userId = userId; }
    // 获取关联的会话编号
    public UUID getConversationId() { return conversationId; }
    // 设置关联的会话编号
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }
    // 获取搜索的问题文字
    public String getQueryText() { return queryText; }
    // 设置搜索的问题文字
    public void setQueryText(String queryText) { this.queryText = queryText; }
    // 获取使用的搜索模式
    public RetrievalMode getRetrievalMode() { return retrievalMode; }
    // 设置使用的搜索模式
    public void setRetrievalMode(RetrievalMode retrievalMode) { this.retrievalMode = retrievalMode; }
    // 获取分类筛选条件
    public String getCategoryFilter() { return categoryFilter; }
    // 设置分类筛选条件
    public void setCategoryFilter(String categoryFilter) { this.categoryFilter = categoryFilter; }
    // 获取期望返回的最大条数
    public int getTopK() { return topK; }
    // 设置期望返回的最大条数
    public void setTopK(int topK) { this.topK = topK; }
    // 获取实际搜到的结果数量
    public int getResultCount() { return resultCount; }
    // 设置实际搜到的结果数量
    public void setResultCount(int resultCount) { this.resultCount = resultCount; }
    // 获取最高匹配得分
    public double getTopScore() { return topScore; }
    // 设置最高匹配得分
    public void setTopScore(double topScore) { this.topScore = topScore; }
    // 查看搜索结果是否足够支撑回答
    public boolean isGrounded() { return grounded; }
    // 设置搜索结果是否足够支撑回答
    public void setGrounded(boolean grounded) { this.grounded = grounded; }
    // 获取搜索耗时（毫秒）
    public long getLatencyMs() { return latencyMs; }
    // 设置搜索耗时（毫秒）
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    // 获取命中的文档碎片编号列表 JSON
    public String getRetrievedChunkIdsJson() { return retrievedChunkIdsJson; }
    // 设置命中的文档碎片编号列表 JSON
    public void setRetrievedChunkIdsJson(String retrievedChunkIdsJson) { this.retrievedChunkIdsJson = retrievedChunkIdsJson; }
    // 获取日志创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置日志创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
