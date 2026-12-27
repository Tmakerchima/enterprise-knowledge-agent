package com.enterprise.knowledge.ai;

// 导入配置读取、JSON 转换、日志和 Spring 装配工具箱
import com.enterprise.knowledge.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;

// AI 装配车间：开机时根据环境变量决定用哪套 AI 大脑
@Configuration
public class AiProviderConfig {

    // 准备日志小本本，用来记录开机选了哪个 AI 方案
    private static final Logger log = LoggerFactory.getLogger(AiProviderConfig.class);

    // 告诉 Spring 把选好的 AI 客户端注册成全局唯一的工具给全项目用
    @Bean
    public AiModelClient aiModelClient(AppProperties properties,
                                       ObjectMapper objectMapper,
                                       AiUsageService usageService) {
        // 按配置参数挑出最合适的 AI 客户端
        return resolveClient(properties.getAi(), objectMapper, usageService);
    }

    // 核心选型工厂：分别选出聊天大脑和向量大脑，按需拼装在一起
    public static AiModelClient resolveClient(AppProperties.Ai aiConfig,
                                              ObjectMapper objectMapper,
                                              AiUsageService usageService) {
        // 读取聊天模式配置并转成小写，没配就默认用 openai
        String provider = aiConfig.getProvider() == null
                ? "openai"
                : aiConfig.getProvider().trim().toLowerCase(Locale.ROOT);
        // 读取向量模式配置并转成小写，没配就默认用 auto 自动判断
        String embeddingProvider = aiConfig.getEmbeddingProvider() == null
                ? "auto"
                : aiConfig.getEmbeddingProvider().trim().toLowerCase(Locale.ROOT);

        // 先准备好离线本地测试版 AI 备用
        LocalTestAiClient localClient = new LocalTestAiClient(usageService);
        // 再准备好连接云端 OpenAI/DeepSeek 接口的真实 AI 客户端
        OpenAiCompatibleAiClient openAiClient = new OpenAiCompatibleAiClient(aiConfig, objectMapper, usageService);

        // 先决定谁来负责聊天回答
        AiModelClient chatClient;
        // 如果明确指定本地测试模式，就直接用离线版
        if ("local-test".equals(provider)) {
            // 选用本地测试客户端
            chatClient = localClient;
            // 在日志里提醒大家当前是离线测试模式
            log.warn("AI chat provider explicitly set to 'local-test' (offline deterministic test/preview mode; aiConfigured=false)");
        // 如果是自动模式，有密钥就用真 AI，没密钥就自动退回离线版
        } else if ("auto".equals(provider)) {
            // 检查是不是填了有效的 API 密钥
            if (openAiClient.isConfigured()) {
                // 有钥匙就启用云端真实 AI
                chatClient = openAiClient;
                // 记录成功切到云端聊天模型
                log.info("AI provider 'auto' detected valid AI_API_KEY -> using OpenAI-compatible chat '{}' (baseUrl={})",
                        openAiClient.chatModelName(), aiConfig.getBaseUrl());
            } else {
                // 没钥匙就老实退回离线测试版，绝不装假
                chatClient = localClient;
                // 打印提示说明没填密钥，已切回本地测试版
                log.warn("AI provider 'auto' found no AI_API_KEY -> falling back transparently to 'local-test' (aiConfigured=false)");
            }
        } else {
            // 明确指定 openai 模式时，直接用云端客户端（没密钥会直接报错）
            chatClient = openAiClient;
            // 打印云端配置详情方便排查
            log.info("Configured AI provider '{}' (baseUrl={}, chatModel={}, configured={})",
                    openAiClient.providerName(), aiConfig.getBaseUrl(),
                    openAiClient.chatModelName(), openAiClient.isConfigured());
        }

        // 再决定谁来负责把文字算成向量
        AiModelClient embeddingClient;
        // 如果指定本地算向量，就直接用离线向量器
        if ("local-test".equals(embeddingProvider)) {
            // 选用本地 384 维向量器
            embeddingClient = localClient;
        // 如果指定云端算向量，就用云端客户端
        } else if ("openai".equals(embeddingProvider)) {
            // 选用云端向量接口
            embeddingClient = openAiClient;
        } else {
            // 自动模式：先把接口网址转小写方便识别厂商
            String baseUrlLower = aiConfig.getBaseUrl() == null ? "" : aiConfig.getBaseUrl().toLowerCase(Locale.ROOT);
            // 如果聊天本来就是离线版，算向量也跟着离线
            if (chatClient == localClient) {
                // 保持全部离线
                embeddingClient = localClient;
            // 如果接口是 DeepSeek（它不提供算向量接口），自动切到本地算向量防 404
            } else if (baseUrlLower.contains("deepseek")) {
                // 向量走本地 384 维，避免调用 DeepSeek 报错
                embeddingClient = localClient;
                // 记录自动识别了 DeepSeek 并拆分了向量引擎
                log.info("AI embedding provider 'auto' detected DeepSeek baseUrl -> routing embeddings to 'local-test' (384-dim)");
            } else {
                // 其他云端服务（如 OpenAI）聊天和向量都走云端
                embeddingClient = openAiClient;
            }
        }

        // 如果聊天和向量刚好是同一个客户端，直接返回它不用多包一层
        if (chatClient == embeddingClient) {
            // 返回单一客户端
            return chatClient;
        }
        // 日志记录当前拼装好的“双引擎”方案
        log.info("Composed split AI client: chatProvider='{}' (model='{}', configured={}), embeddingProvider='{}' (model='{}')",
                chatClient.providerName(), chatClient.chatModelName(), chatClient.isConfigured(),
                embeddingClient.providerName(), embeddingClient.embeddingModelName());
        // 用组合客户端把两个引擎拼在一起返回
        return new CompositeAiModelClient(chatClient, embeddingClient);
    }
}
