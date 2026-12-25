package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(AiProviderConfig.class);

    @Bean
    public AiModelClient aiModelClient(AppProperties properties,
                                       ObjectMapper objectMapper,
                                       AiUsageService usageService) {
        String provider = properties.getAi().getProvider() == null
                ? "openai"
                : properties.getAi().getProvider().trim().toLowerCase();

        if ("local-test".equals(provider)) {
            log.warn("AI provider explicitly set to 'local-test' (offline deterministic test/preview mode; aiConfigured=false)");
            return new LocalTestAiClient(usageService);
        }
        OpenAiCompatibleAiClient client = new OpenAiCompatibleAiClient(properties.getAi(), objectMapper, usageService);
        log.info("Configured AI provider '{}' (baseUrl={}, chatModel={}, embeddingModel={}, configured={})",
                client.providerName(), properties.getAi().getBaseUrl(),
                client.chatModelName(), client.embeddingModelName(), client.isConfigured());
        return client;
    }
}
