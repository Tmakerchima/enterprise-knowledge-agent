package com.enterprise.knowledge.agent.tool;

// 引入检索模式枚举、用户身份对象以及 Map 和 UUID 工具类
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.security.UserPrincipal;

import java.util.Map;
import java.util.UUID;

// 智能体工具标准接口：给 AI 装备的每一把“工具”（查库、算报销、看目录、发通知）都必须按这张图纸造
public interface AgentTool {

    // 工具开工时随身携带的上下文包：告诉工具谁在调用、在哪场对话、什么检索偏好和目标公司范围
    record ToolContext(
            // 发起调用的当前登录用户凭据（用于租户与权限隔离）
            UserPrincipal principal,
            // 所属对话编号
            UUID conversationId,
            // 所属智能体运行任务编号
            UUID runId,
            // 首选的检索模式
            RetrievalMode retrievalMode,
            // 首选的返回结果条数上限
            int topK,
            // 可选的目标公司空间 ID（仅全球管理员指定跨租户范围时有效）
            UUID targetWorkspaceId
    ) {
        // 兼容老调用方的 5 参数快捷构造函数：默认不跨公司（targetWorkspaceId 为 null）
        public ToolContext(UserPrincipal principal, UUID conversationId, UUID runId, RetrievalMode retrievalMode, int topK) {
            // 委托给完整的 6 参数主构造函数
            this(principal, conversationId, runId, retrievalMode, topK, null);
        }
    }

    // 工具干完活后交回的统一成果包裹：是否成功、结构化数据字典、给人类和 AI 看的文字总结
    record ToolExecutionResult(
            // 工具是否顺利跑完没有出错
            boolean success,
            // 结构化的机器可读输出数据（JSON 字典）
            Map<String, Object> data,
            // 简洁清晰的人类可读摘要文本
            String summaryText
    ) {}

    // 工具的唯一代号名（例如 rag_search、reimbursement_calculator）
    String name();

    // 工具的功能简介，用来给规划器和管理员看懂它是干啥的
    String description();

    // 标明这是不是“危险/敏感工具”：返回 true 就会先按暂停键等人类管理员审批
    boolean sensitive();

    // 工具的输入参数 JSON Schema 体检表，调用前必须逐项验合格
    Map<String, Object> inputSchema();

    // 工具的输出结果 JSON Schema 说明表
    Map<String, Object> outputSchema();

    // 真正动手干活的执行方法：接收上下文和校验合格的参数包，交回执行结果
    ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments);
}