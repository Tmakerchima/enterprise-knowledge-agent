package com.enterprise.knowledge.agent;

import com.enterprise.knowledge.common.exception.IllegalStateTransitionException;
import com.enterprise.knowledge.domain.entity.AgentRun;
import com.enterprise.knowledge.domain.enums.AgentRunState;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Strict finite state machine governing all AgentRun lifecycle transitions.
 * Any transition outside the explicit whitelist throws IllegalStateTransitionException.
 */
@Component
public class AgentStateMachine {

    private static final Map<AgentRunState, Set<AgentRunState>> ALLOWED_TRANSITIONS = new EnumMap<>(AgentRunState.class);

    static {
        ALLOWED_TRANSITIONS.put(AgentRunState.CREATED, EnumSet.of(
                AgentRunState.PLANNING, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.PLANNING, EnumSet.of(
                AgentRunState.TOOL_VALIDATION, AgentRunState.RETRIEVING, AgentRunState.SYNTHESIZING,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.TOOL_VALIDATION, EnumSet.of(
                AgentRunState.RETRIEVING, AgentRunState.TOOL_EXECUTING, AgentRunState.AWAITING_APPROVAL,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.RETRIEVING, EnumSet.of(
                AgentRunState.SYNTHESIZING, AgentRunState.TOOL_VALIDATION,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.TOOL_EXECUTING, EnumSet.of(
                AgentRunState.SYNTHESIZING, AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.AWAITING_APPROVAL, EnumSet.of(
                AgentRunState.TOOL_EXECUTING, AgentRunState.SYNTHESIZING,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.SYNTHESIZING, EnumSet.of(
                AgentRunState.COMPLETED, AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.INTERRUPTED, EnumSet.of(
                AgentRunState.PLANNING, AgentRunState.RETRIEVING, AgentRunState.TOOL_EXECUTING,
                AgentRunState.SYNTHESIZING, AgentRunState.FAILED));
        ALLOWED_TRANSITIONS.put(AgentRunState.COMPLETED, EnumSet.noneOf(AgentRunState.class));
        ALLOWED_TRANSITIONS.put(AgentRunState.FAILED, EnumSet.noneOf(AgentRunState.class));
    }

    public boolean isTransitionAllowed(AgentRunState from, AgentRunState to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public Set<AgentRunState> allowedTargets(AgentRunState from) {
        return Set.copyOf(ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()));
    }

    public AgentRunState transition(AgentRun run, AgentRunState targetState, String currentStep) {
        AgentRunState current = run.getState();
        if (!isTransitionAllowed(current, targetState)) {
            throw new IllegalStateTransitionException(current, targetState);
        }
        run.setPreviousState(current);
        run.setState(targetState);
        if (currentStep != null) {
            run.setCurrentStep(currentStep);
        }
        if (targetState == AgentRunState.COMPLETED || targetState == AgentRunState.FAILED) {
            run.setCompletedAt(Instant.now());
        }
        return current;
    }
}
