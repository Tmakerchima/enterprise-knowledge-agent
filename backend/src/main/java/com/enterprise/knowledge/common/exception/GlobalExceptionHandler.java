// 这个文件放在公共异常文件夹里
package com.enterprise.knowledge.common.exception;

// 引入错误回执单、日志记录器、Spring 异常处理工具和常见异常类
import com.enterprise.knowledge.common.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.LinkedHashMap;
import java.util.Map;

// 贴上全局拦截标签，整个后端任何接口报错都会由这里统一兜底处理
@RestControllerAdvice
// 全局异常大管家，把各种乱七八糟的报错都整理成漂亮的 JSON 发给前端
public class GlobalExceptionHandler {

    // 创建一个日志本，专门记下意料之外的严重错误方便程序员排查
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 专门捕获我们自己抛出的 ApiException 业务异常
    @ExceptionHandler(ApiException.class)
    // 把业务异常翻译成标准的错误回执单返回给前端
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
        // 判断有没有带字段校验错误，有就填带清单的单子，没有就填普通单子
        ErrorResponse body = ex.getValidationErrors() != null && !ex.getValidationErrors().isEmpty()
                ? ErrorResponse.ofValidation(
                ex.getStatus().value(),
                ex.getStatus().getReasonPhrase(),
                ex.getCode(),
                ex.getMessage(),
                request.getRequestURI(),
                ex.getValidationErrors())
                : ErrorResponse.of(
                ex.getStatus().value(),
                ex.getStatus().getReasonPhrase(),
                ex.getCode(),
                ex.getMessage(),
                request.getRequestURI());
        // 按异常里写的状态码，把回执单打包发回去
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    // 专门捕获请求参数自动校验失败的异常（比如必填项没填）
    @ExceptionHandler(MethodArgumentNotValidException.class)
    // 把所有填错的表单字段一个个收集起来告诉前端
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        // 准备一个按顺序保存的空字典，用来装“字段名 -> 错误提示”
        Map<String, String> errors = new LinkedHashMap<>();
        // 挨个翻看每一条校验不通过的字段
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            // 把出错的字段名和提示语放进字典里
            errors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        // 把收集好的字段错误打包成 400 校验错误回执单
        ErrorResponse body = ErrorResponse.ofValidation(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "VALIDATION_ERROR",
                "Request validation failed",
                request.getRequestURI(),
                errors
        );
        // 返回 400 Bad Request 响应
        return ResponseEntity.badRequest().body(body);
    }

    // 专门捕获前端传来的 JSON 格式写坏了、服务器读不懂的异常
    @ExceptionHandler(HttpMessageNotReadableException.class)
    // 提醒调用方发过来的 JSON 语法有问题
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        // 填一张 400 错误单，写明是 JSON 格式损坏
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "INVALID_JSON",
                "Malformed JSON request payload",
                request.getRequestURI()
        );
        // 返回 400 Bad Request 响应
        return ResponseEntity.badRequest().body(body);
    }

    // 专门捕获上传文件太大的异常
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    // 提醒用户上传的文件超过了允许的最大体积
    public ResponseEntity<ErrorResponse> handleMaxUpload(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        // 填一张 413 文件过大错误单
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.PAYLOAD_TOO_LARGE.value(),
                HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
                "FILE_TOO_LARGE",
                "Uploaded file exceeds maximum allowed size",
                request.getRequestURI()
        );
        // 返回 413 Payload Too Large 响应
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(body);
    }

    // 专门捕获 Spring Security 拦下来的“没权限”异常
    @ExceptionHandler(AccessDeniedException.class)
    // 礼貌地拒绝没有权限访问这个资源的请求
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        // 填一张 403 禁止访问错误单
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "FORBIDDEN",
                "Insufficient permissions for this resource",
                request.getRequestURI()
        );
        // 返回 403 Forbidden 响应
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    // 最后一道防线：捕获前面没覆盖到的所有未知异常
    @ExceptionHandler(Exception.class)
    // 悄悄记下详细日志，但只给前端返回安全简洁的 500 提示
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        // 把出错路径和完整报错堆栈写进后台日志，方便修 Bug
        log.error("Unhandled exception at {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        // 填一张 500 服务器内部错误单，不把敏感代码细节漏给外部
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                "INTERNAL_ERROR",
                "An unexpected internal error occurred",
                request.getRequestURI()
        );
        // 返回 500 Internal Server Error 响应
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
