package com.enterprise.knowledge.agent.tool;

import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.security.UserPrincipal;

import java.util.Map;
import java.util.UUID;

public interface AgentTool {

    record ToolContext(
            UserPrincipal principal,
            UUID conversationId,
            UUID runId,
            RetrievalMode retrievalMode,
            int topK,
            UUID targetWorkspaceId
    ) {
        public ToolContext(UserPrincipal principal, UUID conversationId, UUID runId, RetrievalMode retrievalMode, int topK) {
            this(principal, conversationId, runId, retrievalMode, topK, null);
        }
    }

    record ToolExecutionResult(
            boolean success,
            Map<String, Object> data,
            String summaryText
    ) {}

    String name();

    String description();

    boolean sensitive();

    Map<String, Object> inputSchema();

    Map<String, Object> outputSchema();

    ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments);
}
