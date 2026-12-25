package com.enterprise.knowledge.repository;

import com.enterprise.knowledge.domain.entity.AgentStepTrace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AgentStepTraceRepository extends JpaRepository<AgentStepTrace, UUID> {
    List<AgentStepTrace> findByWorkspaceIdAndAgentRunIdOrderByStepOrderAsc(UUID workspaceId, UUID agentRunId);
    int countByWorkspaceIdAndAgentRunId(UUID workspaceId, UUID agentRunId);
}
