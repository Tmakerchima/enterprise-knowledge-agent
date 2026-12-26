package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.ApiUsageLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface ApiUsageLogRepository extends JpaRepository<ApiUsageLog, UUID> {
    List<ApiUsageLog> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    List<ApiUsageLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("SELECT COALESCE(SUM(u.promptTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumPromptTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT COALESCE(SUM(u.completionTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumCompletionTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumTotalTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT COALESCE(SUM(u.estimatedCostUsd), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    BigDecimal sumEstimatedCostByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT COALESCE(SUM(u.promptTokens), 0) FROM ApiUsageLog u")
    long sumPromptTokensGlobal();

    @Query("SELECT COALESCE(SUM(u.completionTokens), 0) FROM ApiUsageLog u")
    long sumCompletionTokensGlobal();

    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM ApiUsageLog u")
    long sumTotalTokensGlobal();

    @Query("SELECT COALESCE(SUM(u.estimatedCostUsd), 0) FROM ApiUsageLog u")
    BigDecimal sumEstimatedCostGlobal();
}
