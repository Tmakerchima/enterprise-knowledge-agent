package com.enterprise.knowledge.agent;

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

@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final JsonUtils jsonUtils;

    public IdempotencyService(IdempotencyRecordRepository repository, JsonUtils jsonUtils) {
        this.repository = repository;
        this.jsonUtils = jsonUtils;
    }

    public record ReplayResult<T>(int statusCode, T body) {}

    @Transactional(readOnly = true)
    public <T> Optional<ReplayResult<T>> findReplay(UUID workspaceId,
                                                    UUID userId,
                                                    String idempotencyKey,
                                                    String endpoint,
                                                    String requestFingerprint,
                                                    Class<T> responseType) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        String trimmedKey = idempotencyKey.trim();
        String reqHash = HashUtils.sha256Hex(requestFingerprint);
        Optional<IdempotencyRecord> existing = repository.findByWorkspaceIdAndUserIdAndIdempotencyKeyAndEndpoint(
                workspaceId, userId, trimmedKey, endpoint);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        IdempotencyRecord record = existing.get();
        if (!record.getRequestHash().equals(reqHash)) {
            throw DomainExceptions.conflict("IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key '" + trimmedKey + "' was already used with a different request payload");
        }
        T parsed = jsonUtils.fromJson(record.getResponseBody(), responseType);
        return Optional.of(new ReplayResult<>(record.getResponseStatus(), parsed));
    }

    @Transactional
    public void saveRecord(UUID workspaceId,
                           UUID userId,
                           String idempotencyKey,
                           String endpoint,
                           String requestFingerprint,
                           int statusCode,
                           Object responseBody) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String trimmedKey = idempotencyKey.trim();
        if (trimmedKey.length() > 128) {
            trimmedKey = trimmedKey.substring(0, 128);
        }
        IdempotencyRecord record = new IdempotencyRecord();
        record.setWorkspaceId(workspaceId);
        record.setUserId(userId);
        record.setIdempotencyKey(trimmedKey);
        record.setEndpoint(endpoint);
        record.setRequestHash(HashUtils.sha256Hex(requestFingerprint));
        record.setResponseStatus(statusCode);
        record.setResponseBody(jsonUtils.toJson(responseBody));
        try {
            repository.save(record);
        } catch (DataIntegrityViolationException ignored) {
            // Concurrent duplicate insert for the same key; original record wins
        }
    }
}
