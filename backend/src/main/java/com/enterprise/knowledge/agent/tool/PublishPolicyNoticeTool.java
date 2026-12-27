package com.enterprise.knowledge.agent.tool;

// 引入 Spring 组件注解、时间戳和常用集合类
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

/**
 * SENSITIVE external action tool: publishing an enterprise policy notice requires
 * explicit ADMIN human-in-the-loop approval before execution.
 */
// 敏感对外操作工具（publish_policy_notice）：负责发布全员或部门政策公告，必须先过人类管理员审批门控才能执行！
@Component
public class PublishPolicyNoticeTool implements AgentTool {

    // 工具代号名：publish_policy_notice
    @Override
    public String name() {
        // 返回发通知工具名
        return "publish_policy_notice";
    }

    // 工具用途说明（醒目标注 SENSITIVE 和需要 ADMIN 审批）
    @Override
    public String description() {
        // 说明这是一个会对外发布公告的敏感工具，执行前必须经过管理员批准
        return "SENSITIVE: Publishes an enterprise policy announcement to a target audience. Requires ADMIN approval before execution.";
    }

    // 亮出敏感红牌！返回 true 后，执行引擎看到它就会立刻暂停并生成审批单交给管理员
    @Override
    public boolean sensitive() {
        // 明确标记为敏感高危工具
        return true;
    }

    // 定义发通知的参数体检表：标题、受众和正文全部必填，严格限制长度和受众枚举
    @Override
    public Map<String, Object> inputSchema() {
        // 逐个声明合法字段的格式规则
        Map<String, Object> props = new LinkedHashMap<>();
        // 通知标题：2 到 120 字字符串
        props.put("title", Map.of("type", "string", "minLength", 2, "maxLength", 120));
        // 目标受众：只能选全体员工、财务部或仅管理员
        props.put("audience", Map.of("type", "string", "enum", List.of("ALL_EMPLOYEES", "FINANCE", "ADMIN_ONLY")));
        // 通知正文：5 到 2000 字字符串
        props.put("content", Map.of("type", "string", "minLength", 5, "maxLength", 2000));
        // 返回完整 JSON Schema
        return Map.of(
                "type", "object",
                "required", List.of("title", "audience", "content"),
                "additionalProperties", false,
                "properties", props
        );
    }

    // 定义发通知的输出结构说明书：返回公告编号、发布时间、状态和受众
    @Override
    public Map<String, Object> outputSchema() {
        // 声明返回字典的字段类型
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "noticeId", Map.of("type", "string"),
                        "publishedAt", Map.of("type", "string"),
                        "status", Map.of("type", "string"),
                        "audience", Map.of("type", "string")
                )
        );
    }

    // 只有在管理员点击“批准”之后才会被真正调用：生成正式通知编号、记下发布时间并返回回执
    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        // 取出已审过的通知标题
        String title = (String) arguments.get("title");
        // 取出已审过的目标受众
        String audience = (String) arguments.get("audience");
        // 取出已审过的通知正文
        String content = (String) arguments.get("content");

        // 生成一条带前缀的唯一公告编号（如 NOTICE-A1B2C3D4）
        String noticeId = "NOTICE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        // 盖上正式发布的当前 UTC 时间戳
        Instant publishedAt = Instant.now();

        // 整理结构化发布回执字典，存进审批记录便于事后审计
        Map<String, Object> data = new LinkedHashMap<>();
        // 写入公告编号
        data.put("noticeId", noticeId);
        // 写入公告标题
        data.put("title", title);
        // 写入目标受众
        data.put("audience", audience);
        // 写入公告正文
        data.put("content", content);
        // 写入发布时间字符串
        data.put("publishedAt", publishedAt.toString());
        // 写入所属公司工作空间 ID
        data.put("workspaceId", context.principal().workspaceId().toString());
        // 写入已发布状态标记
        data.put("status", "PUBLISHED");

        // 拼一段清晰体面的中文发布成功回执呈现给用户
        String summary = String.format(
                "已通过管理员审批并成功发布企业政策通知：\n- **通知编号**：`%s`\n- **标题**：%s\n- **目标受众**：`%s`\n- **发布时间**：%s\n- **通知正文**：%s",
                noticeId, title, audience, publishedAt, content
        );
        // 返回执行成功结果
        return new ToolExecutionResult(true, data, summary);
    }
}