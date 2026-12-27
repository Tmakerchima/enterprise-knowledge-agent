// 这个文件放在数据仓库文件夹里，专门负责读写数据库里的表
package com.enterprise.knowledge.repository;

// 引入智能体任务实体、分页工具、JPA 仓库接口和常用集合类型
import com.enterprise.knowledge.domain.entity.AgentRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// AI 任务仓库管理员，继承 JpaRepository 就自动拥有增删改查超能力
public interface AgentRunRepository extends JpaRepository<AgentRun, UUID> {
    // 按创建时间倒序分页查出某家公司最近的 AI 任务记录
    List<AgentRun> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId, Pageable pageable);
    // 按创建时间倒序分页查出某家公司里某位员工自己的 AI 任务记录
    List<AgentRun> findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(UUID workspaceId, UUID userId, Pageable pageable);
    // 超级管理员专用：按时间倒序分页查出全平台所有公司的 AI 任务
    List<AgentRun> findAllByOrderByCreatedAtDesc(Pageable pageable);
    // 按任务编号和公司编号精准查找一条任务，防止越权看到别家公司的任务
    Optional<AgentRun> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    // 按公司、用户和防重钥匙查找旧任务，避免手抖重复点两次执行
    Optional<AgentRun> findByWorkspaceIdAndUserIdAndIdempotencyKey(UUID workspaceId, UUID userId, String idempotencyKey);
    // 统计某家公司一共跑过多少次 AI 任务
    long countByWorkspaceId(UUID workspaceId);
}
