package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.ai.dto.AiDtos.*;

import java.util.List;
import java.util.function.Consumer;

public interface AiModelClient {

    String providerName();

    boolean isConfigured();

    String chatModelName();

    default String embeddingProviderName() {
        return providerName();
    }

    String embeddingModelName();

    AiEmbeddingResponse embed(List<String> texts);

    AiChatResponse chat(AiChatRequest request);

    AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer);
}
