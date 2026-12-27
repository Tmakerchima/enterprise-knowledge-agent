// 这个文件放在公共异常文件夹里
package com.enterprise.knowledge.common.exception;

// 引入 HTTP 状态码和键值对集合工具
import org.springframework.http.HttpStatus;

import java.util.Map;

// 业务异常快捷工具箱，把常见报错做成按钮，随用随取
public final class DomainExceptions {
    // 私有化构造方法，防止别人白白 new 出这个纯工具类
    private DomainExceptions() {}

    // 造一个“找不到东西”的 404 异常，比如文档或用户不存在
    public static ApiException notFound(String message) {
        // 返回 404 状态码和 RESOURCE_NOT_FOUND 代号
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }

    // 造一个“禁止访问”的 403 异常，比如普通员工想看机密文档
    public static ApiException forbidden(String message) {
        // 返回 403 状态码和 FORBIDDEN 代号
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    // 造一个“未登录或身份无效”的 401 异常
    public static ApiException unauthorized(String message) {
        // 返回 401 状态码和 UNAUTHORIZED 代号
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    // 造一个“请求参数不对”的 400 异常
    public static ApiException badRequest(String code, String message) {
        // 返回 400 状态码和调用方指定的错误代号
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    // 造一个“数据冲突”的 409 异常，比如重复提交或状态打架
    public static ApiException conflict(String code, String message) {
        // 返回 409 状态码和冲突代号
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    // 造一个“AI 还没配置好密钥”的 503 异常
    public static ApiException aiNotConfigured(String message) {
        // 返回 503 服务暂不可用状态码
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED", message);
    }

    // 造一个“外部 AI 服务商出故障”的 502 异常
    public static ApiException aiUpstream(String code, String message, Throwable cause) {
        // 没给代号就默认用 AI_PROVIDER_ERROR，并带上原始报错线索
        return new ApiException(HttpStatus.BAD_GATEWAY, code == null ? "AI_PROVIDER_ERROR" : code, message, null, cause);
    }

    // 造一个带详细字段错误表的 400 参数校验异常
    public static ApiException validation(String code, String message, Map<String, String> errors) {
        // 返回 400 状态码并附上每个字段错在哪里
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, errors);
    }
}
