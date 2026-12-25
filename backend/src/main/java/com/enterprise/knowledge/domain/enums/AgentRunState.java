package com.enterprise.knowledge.domain.enums;

public enum AgentRunState {
    CREATED,
    PLANNING,
    TOOL_VALIDATION,
    RETRIEVING,
    TOOL_EXECUTING,
    AWAITING_APPROVAL,
    SYNTHESIZING,
    COMPLETED,
    INTERRUPTED,
    FAILED
}
