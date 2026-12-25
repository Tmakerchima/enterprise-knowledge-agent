package com.enterprise.knowledge.agent.tool;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

/**
 * SENSITIVE external action tool: publishing an enterprise policy notice requires
 * explicit ADMIN human-in-the-loop approval before execution.
 */
@Component
public class PublishPolicyNoticeTool implements AgentTool {

    @Override
    public String name() {
        return "publish_policy_notice";
    }

    @Override
    public String description() {
        return "SENSITIVE: Publishes an enterprise policy announcement to a target audience. Requires ADMIN approval before execution.";
    }

    @Override
    public boolean sensitive() {
        return true;
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", Map.of("type", "string", "minLength", 2, "maxLength", 120));
        props.put("audience", Map.of("type", "string", "enum", List.of("ALL_EMPLOYEES", "FINANCE", "ADMIN_ONLY")));
        props.put("content", Map.of("type", "string", "minLength", 5, "maxLength", 2000));
        return Map.of(
                "type", "object",
                "required", List.of("title", "audience", "content"),
                "additionalProperties", false,
                "properties", props
        );
    }

    @Override
    public Map<String, Object> outputSchema() {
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

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String title = (String) arguments.get("title");
        String audience = (String) arguments.get("audience");
        String content = (String) arguments.get("content");

        String noticeId = "NOTICE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Instant publishedAt = Instant.now();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("noticeId", noticeId);
        data.put("title", title);
        data.put("audience", audience);
        data.put("content", content);
        data.put("publishedAt", publishedAt.toString());
        data.put("workspaceId", context.principal().workspaceId().toString());
        data.put("status", "PUBLISHED");

        String summary = String.format(
                "已通过管理员审批并成功发布企业政策通知：\n- **通知编号**：`%s`\n- **标题**：%s\n- **目标受众**：`%s`\n- **发布时间**：%s\n- **通知正文**：%s",
                noticeId, title, audience, publishedAt, content
        );
        return new ToolExecutionResult(true, data, summary);
    }
}
