// 这个文件放在数据库实体文件夹里
package com.enterprise.knowledge.domain.entity;

// 引入 JPA 映射标签、时间点和唯一编号工具
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

// 标记这是一个数据库实体类
@Entity
// 绑定到 idempotency_records 表，用来防止手抖连点两下导致重复扣费或重复执行
@Table(name = "idempotency_records")
public class IdempotencyRecord {

    // 这条防重记录的唯一编号（主键）
    @Id
    private UUID id;

    // 所属公司空间的编号
    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    // 发送这次请求的用户编号
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // 前端附带的防重复钥匙，同一把钥匙再来直接把旧结果还给它
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    // 这次请求访问的是哪个接口路径
    @Column(nullable = false, length = 120)
    private String endpoint;

    // 请求内容的哈希指纹，防止拿同一把钥匙偷偷换不同的参数
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    // 当初成功处理后返回的 HTTP 状态码，比如 200
    @Column(name = "response_status", nullable = false)
    private int responseStatus;

    // 当初返回给前端的完整响应正文，下次重发直接照搬返回
    @Column(name = "response_body", nullable = false, columnDefinition = "TEXT")
    private String responseBody;

    // 这条防重记录存下来的时间
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // 存库前自动补齐缺失的编号和创建时间
    @PrePersist
    void prePersist() {
        // 没给编号就随机生成一个 UUID
        if (id == null) id = UUID.randomUUID();
        // 没填时间就记下现在时刻
        if (createdAt == null) createdAt = Instant.now();
    }

    // 获取防重记录编号
    public UUID getId() { return id; }
    // 设置防重记录编号
    public void setId(UUID id) { this.id = id; }
    // 获取所属公司空间编号
    public UUID getWorkspaceId() { return workspaceId; }
    // 设置所属公司空间编号
    public void setWorkspaceId(UUID workspaceId) { this.workspaceId = workspaceId; }
    // 获取请求发起用户的编号
    public UUID getUserId() { return userId; }
    // 设置请求发起用户的编号
    public void setUserId(UUID userId) { this.userId = userId; }
    // 获取幂等防重钥匙
    public String getIdempotencyKey() { return idempotencyKey; }
    // 设置幂等防重钥匙
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    // 获取请求的接口名称
    public String getEndpoint() { return endpoint; }
    // 设置请求的接口名称
    public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    // 获取请求体哈希指纹
    public String getRequestHash() { return requestHash; }
    // 设置请求体哈希指纹
    public void setRequestHash(String requestHash) { this.requestHash = requestHash; }
    // 获取缓存的响应状态码
    public int getResponseStatus() { return responseStatus; }
    // 设置缓存的响应状态码
    public void setResponseStatus(int responseStatus) { this.responseStatus = responseStatus; }
    // 获取缓存的响应内容正文
    public String getResponseBody() { return responseBody; }
    // 设置缓存的响应内容正文
    public void setResponseBody(String responseBody) { this.responseBody = responseBody; }
    // 获取记录创建时间
    public Instant getCreatedAt() { return createdAt; }
    // 设置记录创建时间
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
