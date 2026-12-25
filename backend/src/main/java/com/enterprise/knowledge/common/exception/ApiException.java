package com.enterprise.knowledge.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final Map<String, String> validationErrors;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null, null);
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> validationErrors) {
        this(status, code, message, validationErrors, null);
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> validationErrors, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.validationErrors = validationErrors;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Map<String, String> getValidationErrors() {
        return validationErrors;
    }
}
