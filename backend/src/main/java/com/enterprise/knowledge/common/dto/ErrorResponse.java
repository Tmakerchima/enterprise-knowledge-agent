// 这个文件放在公共数据传输对象(dto)文件夹里
package com.enterprise.knowledge.common.dto;

// 引入序列化配置、时间点和键值对工具
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

// 如果某些字段是空的，变成 JSON 发给前端时就自动藏起来不显示
@JsonInclude(JsonInclude.Include.NON_NULL)
// 定义统一的错误回执单格式，程序出错时都填这张单子告诉前端
public record ErrorResponse(
        // 记录发生错误的那一刻时间
        Instant timestamp,
        // HTTP 状态数字，比如 404 是找不到，500 是服务器出错
        int status,
        // 状态码对应的英文短名字，比如 Not Found
        String error,
        // 我们系统自定义的错误代号，方便程序精准识别
        String code,
        // 给人类看的具体错误说明文字
        String message,
        // 出错时用户访问的网址路径
        String path,
        // 表单填错时的详细清单：哪个输入框错了、错在哪里
        Map<String, String> validationErrors
) {
    // 快捷工厂方法：快速填好一张普通的错误回执单（不带表单校验清单）
    public static ErrorResponse of(int status, String error, String code, String message, String path) {
        // 用当前时间填好单子，校验错误那一栏留空
        return new ErrorResponse(Instant.now(), status, error, code, message, path, null);
    }

    // 快捷工厂方法：快速填好一张带表单校验错误的回执单
    public static ErrorResponse ofValidation(int status, String error, String code, String message, String path, Map<String, String> validationErrors) {
        // 用当前时间填好单子，把每个填错的字段清单也装进去
        return new ErrorResponse(Instant.now(), status, error, code, message, path, validationErrors);
    }
}
