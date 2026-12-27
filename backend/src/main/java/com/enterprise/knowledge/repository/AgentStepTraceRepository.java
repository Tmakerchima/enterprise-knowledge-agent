// 这个文件放在数据仓库文件夹里
package com.enterprise.knowledge.repository;

// 引入任务步骤轨迹实体、JPA 仓库接口以及列表和编号工具
import com.enterprise.knowledge.domain.entity.AgentStepTrace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

// AI 任务步骤轨迹仓库，用来存取每次任务每一步的行车记录
public interface AgentStepTraceRepository extends JpaRepository<AgentStepTrace, UUID> {
    // 按步骤序号从小到大查出某次任务的全部执行过程，方便按顺序回放
    List<AgentStepTrace> findByWorkspaceIdAndAgentRunIdOrderByStepOrderAsc(UUID workspaceId, UUID agentRunId);
    // 数一数某次 AI 任务目前一共走了多少步
    int countByWorkspaceIdAndAgentRunId(UUID workspaceId, UUID agentRunId);
}
