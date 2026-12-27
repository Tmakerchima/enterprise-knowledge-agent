// 这个文件放在公共异常文件夹里，用来定义统一的报错类型
package com.enterprise.knowledge.common.exception;

// 引入 HTTP 状态码和键值对集合工具
import org.springframework.http.HttpStatus;

import java.util.Map;

// 自定义接口异常类，业务出错时抛出它，就能带回明确的状态码和提示
public class ApiException extends RuntimeException {
    // 要返回给浏览器的 HTTP 状态码，比如 400、403、404
    private final HttpStatus status;
    // 给前端或排查问题用的专属错误代号
    private final String code;
    // 如果参数填错了，这里记录每个出错字段和原因
    private final Map<String, String> validationErrors;

    // 简单版构造方法：只传状态码、错误代号和提示语
    public ApiException(HttpStatus status, String code, String message) {
        // 转交给最完整的构造方法，把没传的两项填成 null
        this(status, code, message, null, null);
    }

    // 带表单校验清单的构造方法：参数检查不通过时用它
    public ApiException(HttpStatus status, String code, String message, Map<String, String> validationErrors) {
        // 转交给最完整的构造方法，底层原始异常留空
        this(status, code, message, validationErrors, null);
    }

    // 最完整的构造方法：可以同时带上校验清单和引发这次报错的原始异常
    public ApiException(HttpStatus status, String code, String message, Map<String, String> validationErrors, Throwable cause) {
        // 把错误说明和原始异常交给父类 RuntimeException 保存
        super(message, cause);
        // 记下 HTTP 状态码
        this.status = status;
        // 记下自定义错误代号
        this.code = code;
        // 记下参数校验错误清单
        this.validationErrors = validationErrors;
    }

    // 获取这个异常对应的 HTTP 状态码
    public HttpStatus getStatus() {
        // 返回保存好的状态码
        return status;
    }

    // 获取这个异常对应的自定义错误代号
    public String getCode() {
        // 返回保存好的错误代号
        return code;
    }

    // 获取参数校验的详细错误清单
    public Map<String, String> getValidationErrors() {
        // 返回保存好的校验错误表
        return validationErrors;
    }
}
