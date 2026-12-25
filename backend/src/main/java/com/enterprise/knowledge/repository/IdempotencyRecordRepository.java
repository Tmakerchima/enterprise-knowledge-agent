package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {
    Optional<IdempotencyRecord> findByWorkspaceIdAndUserIdAndIdempotencyKeyAndEndpoint(
            UUID workspaceId, UUID userId, String idempotencyKey, String endpoint
    );
}
