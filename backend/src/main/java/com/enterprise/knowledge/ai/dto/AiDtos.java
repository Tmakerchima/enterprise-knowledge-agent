package com.enterprise.knowledge.ai.dto;

// 导入高精度金额计算和列表工具箱
import java.math.BigDecimal;
import java.util.List;

// 打包存放和 AI 聊天、算向量有关的数据盒子（DTO）
public final class AiDtos {
    // 私有构造方法，防止别人误创建这个纯工具外壳的对象
    private AiDtos() {}

    // 一条发给 AI 的对话消息：记录是谁说的（role）和说了什么（content）
    public record AiMessage(String role, String content) {}

    // 记录一次调用 AI 花了多少字数（Token）和大概多少钱（美元）
    public record TokenUsage(
            // 提问消耗的 Token 数
            int promptTokens,
            // AI 回答消耗的 Token 数
            int completionTokens,
            // 总共消耗的 Token 数
            int totalTokens,
            // 估算花费的美元金额
            BigDecimal estimatedCostUsd
    ) {
        // 快速生成一份“0 消耗、0 费用”的空账单
        public static TokenUsage zero() {
            // 返回全 0 的 Token 账单
            return new TokenUsage(0, 0, 0, BigDecimal.ZERO);
        }
    }

    // 发给 AI 聊天的完整请求包裹
    public record AiChatRequest(
            // 要发给 AI 的所有对话消息列表
            List<AiMessage> messages,
            // 控制回答自由度的温度值（越低越严谨、不乱编）
            double temperature,
            // 限制 AI 最多能回复多少个 Token
            int maxTokens,
            // 标记是否已经在知识库里找到了可靠证据
            boolean groundedEvidencePresent,
            // 记录用户最原始的那句提问
            String userQuery
    ) {
        // 快捷构造方法：用默认低温 0.1 和 1200 字上限组装请求
        public AiChatRequest(List<AiMessage> messages, boolean groundedEvidencePresent, String userQuery) {
            // 转发给完整构造方法，保证回答严谨不跑偏
            this(messages, 0.1, 1200, groundedEvidencePresent, userQuery);
        }
    }

    // AI 聊天回复后返回给我们的结果包裹
    public record AiChatResponse(
            // AI 写出来的回答正文
            String content,
            // 提供服务的 AI 厂商名字
            String provider,
            // 实际干活的模型名字
            String model,
            // 本次聊天消耗的 Token 和费用账单
            TokenUsage usage,
            // 这次等 AI 回复一共用了多少毫秒
            long latencyMs
    ) {}

    // AI 把文字变成数字坐标（向量）后的结果包裹
    public record AiEmbeddingResponse(
            // 每段文字对应的数字向量列表
            List<double[]> embeddings,
            // 提供向量服务的厂商名字
            String provider,
            // 实际干活的向量模型名字
            String model,
            // 本次算向量消耗的 Token 账单
            TokenUsage usage,
            // 算完这些向量一共花了多少毫秒
            long latencyMs
    ) {}
}
