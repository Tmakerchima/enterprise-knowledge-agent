// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入检索日志实体、分页工具、JPA 查询注解以及列表和编号工具
import com.enterprise.knowledge.domain.entity.RetrievalLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

// 知识库检索日志仓库，用来看大家的搜索历史和统计搜索速度有多快
public interface RetrievalLogRepository extends JpaRepository<RetrievalLog, UUID> {
    // 按时间倒序分页查出本公司最近的知识库搜索日志
    List<RetrievalLog> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    // 按时间倒序分页查出本公司某位用户自己的搜索日志
    List<RetrievalLog> findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(UUID workspaceId, UUID userId, Pageable pageable);
    // 超级管理员专用：按时间倒序分页查全平台所有公司的搜索日志
    List<RetrievalLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
    // 统计某家公司一共在知识库里搜过多少次资料
    long countByWorkspaceId(UUID workspaceId);

    // 算出这家公司平均每次搜索花多少毫秒，没记录时返回 0
    @Query("SELECT COALESCE(AVG(r.latencyMs), 0) FROM RetrievalLog r WHERE r.workspaceId = :workspaceId")
    double averageLatencyByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    // 算出全平台所有公司平均每次搜索花多少毫秒，没记录时返回 0
    @Query("SELECT COALESCE(AVG(r.latencyMs), 0) FROM RetrievalLog r")
    double averageLatencyGlobal();
}
