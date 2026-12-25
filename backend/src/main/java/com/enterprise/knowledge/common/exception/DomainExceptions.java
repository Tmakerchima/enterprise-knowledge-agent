package com.enterprise.knowledge.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public final class DomainExceptions {
    private DomainExceptions() {}

    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public static ApiException aiNotConfigured(String message) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED", message);
    }

    public static ApiException aiUpstream(String code, String message, Throwable cause) {
        return new ApiException(HttpStatus.BAD_GATEWAY, code == null ? "AI_PROVIDER_ERROR" : code, message, null, cause);
    }

    public static ApiException validation(String code, String message, Map<String, String> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, errors);
    }
}
