package com.enterprise.knowledge.domain.entity;

import com.enterprise.knowledge.domain.enums.RetrievalMode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "retrieval_logs")
public class RetrievalLog {

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "query_text", nullable = false, columnDefinition = "TEXT")
    private String queryText;

    @Enumerated(EnumType.STRING)
    @Column(name = "retrieval_mode", nullable = false, length = 30)
    private RetrievalMode retrievalMode;

    @Column(name = "category_filter", length = 100)
    private String categoryFilter;

    @Column(name = "top_k", nullable = false)
    private int topK;

    @Column(name = "result_count", nullable = false)
    private int resultCount;

    @Column(name = "top_score", nullable = false)
    private double topScore;

    @Column(nullable = false)
    private boolean grounded = true;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    @Column(name = "retrieved_chunk_ids_json", columnDefinition = "TEXT")
    private String retrievedChunkIdsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getWorkspaceId() { return workspaceId; }
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getConversationId() { return conversationId; }
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }
    public String getQueryText() { return queryText; }
    public void setQueryText(String queryText) { this.queryText = queryText; }
    public RetrievalMode getRetrievalMode() { return retrievalMode; }
    public void setRetrievalMode(RetrievalMode retrievalMode) { this.retrievalMode = retrievalMode; }
    public String getCategoryFilter() { return categoryFilter; }
    public void setCategoryFilter(String categoryFilter) { this.categoryFilter = categoryFilter; }
    public int getTopK() { return topK; }
    public void setTopK(int topK) { this.topK = topK; }
    public int getResultCount() { return resultCount; }
    public void setResultCount(int resultCount) { this.resultCount = resultCount; }
    public double getTopScore() { return topScore; }
    public void setTopScore(double topScore) { this.topScore = topScore; }
    public boolean isGrounded() { return grounded; }
    public void setGrounded(boolean grounded) { this.grounded = grounded; }
    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    public String getRetrievedChunkIdsJson() { return retrievedChunkIdsJson; }
    public void setRetrievedChunkIdsJson(String retrievedChunkIdsJson) { this.retrievedChunkIdsJson = retrievedChunkIdsJson; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
