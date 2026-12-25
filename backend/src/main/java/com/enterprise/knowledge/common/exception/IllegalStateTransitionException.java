package com.enterprise.knowledge.common.exception;

import com.enterprise.knowledge.domain.enums.AgentRunState;
import org.springframework.http.HttpStatus;

public class IllegalStateTransitionException extends ApiException {
    private final AgentRunState fromState;
    private final AgentRunState toState;

    public IllegalStateTransitionException(AgentRunState fromState, AgentRunState toState) {
        super(
                HttpStatus.CONFLICT,
                "INVALID_STATE_TRANSITION",
                "Invalid agent state transition from " + fromState + " to " + toState
        );
        this.fromState = fromState;
        this.toState = toState;
    }

    public AgentRunState getFromState() {
        return fromState;
    }

    public AgentRunState getToState() {
        return toState;
    }
}
