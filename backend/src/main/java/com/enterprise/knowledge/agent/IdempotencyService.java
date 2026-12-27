package com.enterprise.knowledge.agent;

// 引入领域异常、哈希工具、JSON 序列化工具、幂等记录实体和数据库仓库
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.common.util.HashUtils;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.domain.entity.IdempotencyRecord;
import com.enterprise.knowledge.repository.IdempotencyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

// 幂等性防重提交守护服务：防止用户手抖连点两次按钮或网络重发导致系统扣两遍费、建两份任务
@Service
public class IdempotencyService {

    // 存放历史幂等键与缓存响应体的数据库仓库
    private final IdempotencyRecordRepository repository;
    // JSON 序列化/反序列化工具，负责把上次结果存成字符串再还原回来
    private final JsonUtils jsonUtils;

    // 构造函数：注入幂等记录仓库和 JSON 工具
    public IdempotencyService(IdempotencyRecordRepository repository, JsonUtils jsonUtils) {
        // 保存仓库引用
        this.repository = repository;
        // 保存 JSON 工具引用
        this.jsonUtils = jsonUtils;
    }

    // 重放结果小包裹：带着上次的 HTTP 状态码和原汁原味的响应对象
    public record ReplayResult<T>(int statusCode, T body) {}

    // 查一查这个幂等键之前是不是已经成功办过一次：如果完全一样的请求就直接把旧结果原样还给它！
    @Transactional(readOnly = true)
    public <T> Optional<ReplayResult<T>> findReplay(UUID workspaceId,
                                                    UUID userId,
                                                    String idempotencyKey,
                                                    String endpoint,
                                                    String requestFingerprint,
                                                    Class<T> responseType) {
        // 如果这次请求压根没带 Idempotency-Key，直接走正常新请求流程
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            // 返回空表示没有历史可重放
            return Optional.empty();
        }
        // 去掉幂等键两头的空白
        String trimmedKey = idempotencyKey.trim();
        // 把这次请求的关键参数做成 SHA-256 指纹，用来校验是不是“同键不同内容”
        String reqHash = HashUtils.sha256Hex(requestFingerprint);
        // 按（租户 + 用户 + 幂等键 + 接口路径）四元组去数据库查历史记录
        Optional<IdempotencyRecord> existing = repository.findByWorkspaceIdAndUserIdAndIdempotencyKeyAndEndpoint(
                workspaceId, userId, trimmedKey, endpoint);
        // 没查到说明是第一次来，放行执行
        if (existing.isEmpty()) {
            // 返回空
            return Optional.empty();
        }
        // 拿到了历史记录
        IdempotencyRecord record = existing.get();
        // 安全核对：如果别人拿同一个幂等键换了不同的请求内容，立刻报 409 冲突防止错乱
        if (!record.getRequestHash().equals(reqHash)) {
            // 抛出幂等键复用冲突异常
            throw DomainExceptions.conflict("IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key '" + trimmedKey + "' was already used with a different request payload");
        }
        // 请求内容一模一样，把上次存好的 JSON 响应还原成 Java 对象直接重放返回
        T parsed = jsonUtils.fromJson(record.getResponseBody(), responseType);
        // 包装成重放结果返回，省去重复计算和重复调用大模型
        return Optional.of(new ReplayResult<>(record.getResponseStatus(), parsed));
    }

    // 当一次带幂等键的请求办完后，把它的指纹和结果记进账本，方便后续重复请求直接复用
    @Transactional
    public void saveRecord(UUID workspaceId,
                           UUID userId,
                           String idempotencyKey,
                           String endpoint,
                           String requestFingerprint,
                           int statusCode,
                           Object responseBody) {
        // 没传幂等键就不需要存底
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            // 直接返回
            return;
        }
        // 清理首尾空格
        String trimmedKey = idempotencyKey.trim();
        // 防止超长幂等键撑爆数据库列宽，最多截留前 128 个字符
        if (trimmedKey.length() > 128) {
            // 截断到 128 字符
            trimmedKey = trimmedKey.substring(0, 128);
        }
        // 组装一条新的幂等记录实体
        IdempotencyRecord record = new IdempotencyRecord();
        // 绑定公司租户 ID
        record.setWorkspaceId(workspaceId);
        // 绑定用户 ID
        record.setUserId(userId);
        // 写入幂等键
        record.setIdempotencyKey(trimmedKey);
        // 写入接口名
        record.setEndpoint(endpoint);
        // 写入请求参数的 SHA-256 指纹
        record.setRequestHash(HashUtils.sha256Hex(requestFingerprint));
        // 写入 HTTP 状态码
        record.setResponseStatus(statusCode);
        // 把响应对象序列化成 JSON 存底
        record.setResponseBody(jsonUtils.toJson(responseBody));
        // 落库保存；万一两个完全相同的请求同一毫秒并发撞车，忽略唯一键冲突让先写入的生效即可
        try {
            // 保存幂等记录
            repository.save(record);
        } catch (DataIntegrityViolationException ignored) {
            // 并发重复写入同一个幂等键时，保留先落库的那份原始记录即可
        }
    }
}