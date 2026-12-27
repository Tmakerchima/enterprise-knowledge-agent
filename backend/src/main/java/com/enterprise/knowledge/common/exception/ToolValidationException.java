// 这个文件放在公共异常文件夹里
package com.enterprise.knowledge.common.exception;

// 引入 HTTP 状态码和键值对集合工具
import org.springframework.http.HttpStatus;

import java.util.Map;

// 工具参数校验异常：当 AI 调用外部工具时传错参数就抛出它
public class ToolValidationException extends ApiException {
    // 记录是哪一个工具的参数检查没通过
    private final String toolName;

    // 构造方法：记下工具名字、报错说明和每个出错参数的详情
    public ToolValidationException(String toolName, String message, Map<String, String> validationErrors) {
        // 交给父类 ApiException，标记为 400 参数错误
        super(HttpStatus.BAD_REQUEST, "TOOL_VALIDATION_ERROR", message, validationErrors);
        // 保存出问题的工具名字
        this.toolName = toolName;
    }

    // 获取校验失败的工具名称
    public String getToolName() {
        // 返回保存好的工具名称
        return toolName;
    }
}
