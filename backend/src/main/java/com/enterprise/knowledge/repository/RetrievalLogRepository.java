package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.RetrievalLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RetrievalLogRepository extends JpaRepository<RetrievalLog, UUID> {
    List<RetrievalLog> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    List<RetrievalLog> findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(UUID workspaceId, UUID userId, Pageable pageable);
    List<RetrievalLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
    long countByWorkspaceId(UUID workspaceId);

    @Query("SELECT COALESCE(AVG(r.latencyMs), 0) FROM RetrievalLog r WHERE r.workspaceId = :workspaceId")
    double averageLatencyByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT COALESCE(AVG(r.latencyMs), 0) FROM RetrievalLog r")
    double averageLatencyGlobal();
}
