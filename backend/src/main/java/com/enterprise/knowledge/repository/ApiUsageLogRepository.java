// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入用量账单实体、分页工具、JPA 查询标签和高精度金额类型
import com.enterprise.knowledge.domain.entity.ApiUsageLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

// AI 调用账单仓库，专门用来查每次大模型的消费流水和汇总总账
public interface ApiUsageLogRepository extends JpaRepository<ApiUsageLog, UUID> {
    // 按时间倒序分页查出某家公司最近的大模型调用流水
    List<ApiUsageLog> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    // 按时间倒序分页查出全平台所有公司的调用流水
    List<ApiUsageLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    // 汇总这家公司一共花了多少输入提示词 Token，没记录时兜底返回 0
    @Query("SELECT COALESCE(SUM(u.promptTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumPromptTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    // 汇总这家公司一共生成了多少模型回复 Token，没记录时返回 0
    @Query("SELECT COALESCE(SUM(u.completionTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumCompletionTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    // 汇总这家公司总共消耗了多少 Token，没记录时返回 0
    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    long sumTotalTokensByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    // 汇总这家公司一共大概花掉了多少美元，没记录时返回 0
    @Query("SELECT COALESCE(SUM(u.estimatedCostUsd), 0) FROM ApiUsageLog u WHERE u.workspaceId = :workspaceId")
    BigDecimal sumEstimatedCostByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    // 超级管理员总账：汇总全平台消耗的输入提示词 Token 总和
    @Query("SELECT COALESCE(SUM(u.promptTokens), 0) FROM ApiUsageLog u")
    long sumPromptTokensGlobal();

    // 超级管理员总账：汇总全平台模型输出回复的 Token 总和
    @Query("SELECT COALESCE(SUM(u.completionTokens), 0) FROM ApiUsageLog u")
    long sumCompletionTokensGlobal();

    // 超级管理员总账：汇总全平台一共用掉的总 Token 数
    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM ApiUsageLog u")
    long sumTotalTokensGlobal();

    // 超级管理员总账：汇总全平台估算累计花费的美元总金额
    @Query("SELECT COALESCE(SUM(u.estimatedCostUsd), 0) FROM ApiUsageLog u")
    BigDecimal sumEstimatedCostGlobal();
}
