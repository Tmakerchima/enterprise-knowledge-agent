package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;

@Configuration
public class AiProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(AiProviderConfig.class);

    @Bean
    public AiModelClient aiModelClient(AppProperties properties,
                                       ObjectMapper objectMapper,
                                       AiUsageService usageService) {
        return resolveClient(properties.getAi(), objectMapper, usageService);
    }

    public static AiModelClient resolveClient(AppProperties.Ai aiConfig,
                                              ObjectMapper objectMapper,
                                              AiUsageService usageService) {
        String provider = aiConfig.getProvider() == null
                ? "openai"
                : aiConfig.getProvider().trim().toLowerCase(Locale.ROOT);
        String embeddingProvider = aiConfig.getEmbeddingProvider() == null
                ? "auto"
                : aiConfig.getEmbeddingProvider().trim().toLowerCase(Locale.ROOT);

        LocalTestAiClient localClient = new LocalTestAiClient(usageService);
        OpenAiCompatibleAiClient openAiClient = new OpenAiCompatibleAiClient(aiConfig, objectMapper, usageService);

        AiModelClient chatClient;
        if ("local-test".equals(provider)) {
            chatClient = localClient;
            log.warn("AI chat provider explicitly set to 'local-test' (offline deterministic test/preview mode; aiConfigured=false)");
        } else if ("auto".equals(provider)) {
            if (openAiClient.isConfigured()) {
                chatClient = openAiClient;
                log.info("AI provider 'auto' detected valid AI_API_KEY -> using OpenAI-compatible chat '{}' (baseUrl={})",
                        openAiClient.chatModelName(), aiConfig.getBaseUrl());
            } else {
                chatClient = localClient;
                log.warn("AI provider 'auto' found no AI_API_KEY -> falling back transparently to 'local-test' (aiConfigured=false)");
            }
        } else {
            chatClient = openAiClient;
            log.info("Configured AI provider '{}' (baseUrl={}, chatModel={}, configured={})",
                    openAiClient.providerName(), aiConfig.getBaseUrl(),
                    openAiClient.chatModelName(), openAiClient.isConfigured());
        }

        AiModelClient embeddingClient;
        if ("local-test".equals(embeddingProvider)) {
            embeddingClient = localClient;
        } else if ("openai".equals(embeddingProvider)) {
            embeddingClient = openAiClient;
        } else {
            // auto embedding provider selection
            String baseUrlLower = aiConfig.getBaseUrl() == null ? "" : aiConfig.getBaseUrl().toLowerCase(Locale.ROOT);
            if (chatClient == localClient) {
                embeddingClient = localClient;
            } else if (baseUrlLower.contains("deepseek")) {
                embeddingClient = localClient;
                log.info("AI embedding provider 'auto' detected DeepSeek baseUrl -> routing embeddings to 'local-test' (384-dim)");
            } else {
                embeddingClient = openAiClient;
            }
        }

        if (chatClient == embeddingClient) {
            return chatClient;
        }
        log.info("Composed split AI client: chatProvider='{}' (model='{}', configured={}), embeddingProvider='{}' (model='{}')",
                chatClient.providerName(), chatClient.chatModelName(), chatClient.isConfigured(),
                embeddingClient.providerName(), embeddingClient.embeddingModelName());
        return new CompositeAiModelClient(chatClient, embeddingClient);
    }
}
