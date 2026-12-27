package com.enterprise.knowledge.ai;

// 导入 AI 请求响应包裹、列表和回调函数工具箱
import com.enterprise.knowledge.ai.dto.AiDtos.*;

import java.util.List;
import java.util.function.Consumer;

// 定义统一的 AI 大脑接口，不管背后接 OpenAI、DeepSeek 还是本地测试都能无缝切换
public interface AiModelClient {

    // 返回当前聊天 AI 厂商的名字
    String providerName();

    // 检查是否真的填好了外部可用的 AI 密钥
    boolean isConfigured();

    // 返回当前用来聊天的模型名字
    String chatModelName();

    // 返回算向量用的厂商名字，默认和聊天厂商一样
    default String embeddingProviderName() {
        // 直接复用聊天厂商的名字
        return providerName();
    }

    // 返回当前把文字变成向量的模型名字
    String embeddingModelName();

    // 把一堆文字转换成计算机能比相似度的数字向量
    AiEmbeddingResponse embed(List<String> texts);

    // 一次性向 AI 提问并等它写完整个答案再返回
    AiChatResponse chat(AiChatRequest request);

    // 像打字机一样边生成边吐字，每吐一段就交给 tokenConsumer 推送给前端
    AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer);

    // 升级版流式打字接口：除了推送正文碎片外，还能同步推送大模型的推理思考碎片（如 DeepSeek reasoning_content）
    default AiChatResponse streamChat(AiChatRequest request,
                                      Consumer<String> tokenConsumer,
                                      Consumer<String> reasoningConsumer) {
        // 默认直接转调普通流式接口，不支持思考流的客户端自然忽略 reasoningConsumer
        return streamChat(request, tokenConsumer);
    }
}
