package com.enterprise.knowledge.ai;

// 导入 AI 数据包裹、列表和流式回调工具箱
import com.enterprise.knowledge.ai.dto.AiDtos.*;

import java.util.List;
import java.util.function.Consumer;

// 组合型 AI 助手：把“聊天大脑”和“算向量大脑”分开搭积木（比如 DeepSeek 聊天 + 本地算向量）
public class CompositeAiModelClient implements AiModelClient {

    // 专门负责回答和流式打字的聊天 AI 客户端
    private final AiModelClient chatClient;
    // 专门负责把文字转成数字向量的向量客户端
    private final AiModelClient embeddingClient;

    // 构造方法：把两个分工不同的 AI 客户端装进组合器里
    public CompositeAiModelClient(AiModelClient chatClient, AiModelClient embeddingClient) {
        // 保存聊天客户端
        this.chatClient = chatClient;
        // 保存向量客户端
        this.embeddingClient = embeddingClient;
    }

    // 返回对外显示的聊天厂商名字
    @Override
    public String providerName() {
        // 直接问聊天客户端它的厂商名
        return chatClient.providerName();
    }

    // 检查聊天大脑有没有配置好真实密钥
    @Override
    public boolean isConfigured() {
        // 直接问聊天客户端是否配置就绪
        return chatClient.isConfigured();
    }

    // 返回当前聊天模型的名字
    @Override
    public String chatModelName() {
        // 直接问聊天客户端的模型名
        return chatClient.chatModelName();
    }

    // 返回负责算向量的厂商名字
    @Override
    public String embeddingProviderName() {
        // 直接问向量客户端它的厂商名
        return embeddingClient.providerName();
    }

    // 返回负责算向量的模型名字
    @Override
    public String embeddingModelName() {
        // 直接问向量客户端的模型名
        return embeddingClient.embeddingModelName();
    }

    // 收到算向量任务时，转交给向量客户端去算
    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        // 调用向量客户端把文字变成数字向量
        return embeddingClient.embed(texts);
    }

    // 收到普通聊天任务时，转交给聊天客户端回答
    @Override
    public AiChatResponse chat(AiChatRequest request) {
        // 调用聊天客户端生成完整答案
        return chatClient.chat(request);
    }

    // 收到流式打字聊天任务时，转交给聊天客户端一边想一边吐字
    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        // 调用聊天客户端流式输出答案
        return chatClient.streamChat(request, tokenConsumer);
    }

    // 收到带推理思考流的聊天任务时，把正文回调和思考回调一并交给聊天客户端
    @Override
    public AiChatResponse streamChat(AiChatRequest request,
                                     Consumer<String> tokenConsumer,
                                     Consumer<String> reasoningConsumer) {
        // 委托聊天客户端同时流式输出回答正文和思考过程
        return chatClient.streamChat(request, tokenConsumer, reasoningConsumer);
    }
}
