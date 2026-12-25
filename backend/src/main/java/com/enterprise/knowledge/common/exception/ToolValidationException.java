package com.enterprise.knowledge.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class ToolValidationException extends ApiException {
    private final String toolName;

    public ToolValidationException(String toolName, String message, Map<String, String> validationErrors) {
        super(HttpStatus.BAD_REQUEST, "TOOL_VALIDATION_ERROR", message, validationErrors);
        this.toolName = toolName;
    }

    public String getToolName() {
        return toolName;
    }
}
