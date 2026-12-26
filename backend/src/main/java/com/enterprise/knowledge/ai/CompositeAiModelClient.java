package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.ai.dto.AiDtos.*;

import java.util.List;
import java.util.function.Consumer;

/**
 * Composes separate Chat and Embedding providers (e.g., DeepSeek/OpenAI-compatible
 * chat completion with local-test 384-dim embeddings when the chat provider does not
 * host an /embeddings endpoint).
 */
public class CompositeAiModelClient implements AiModelClient {

    private final AiModelClient chatClient;
    private final AiModelClient embeddingClient;

    public CompositeAiModelClient(AiModelClient chatClient, AiModelClient embeddingClient) {
        this.chatClient = chatClient;
        this.embeddingClient = embeddingClient;
    }

    @Override
    public String providerName() {
        return chatClient.providerName();
    }

    @Override
    public boolean isConfigured() {
        return chatClient.isConfigured();
    }

    @Override
    public String chatModelName() {
        return chatClient.chatModelName();
    }

    @Override
    public String embeddingProviderName() {
        return embeddingClient.providerName();
    }

    @Override
    public String embeddingModelName() {
        return embeddingClient.embeddingModelName();
    }

    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        return embeddingClient.embed(texts);
    }

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        return chatClient.chat(request);
    }

    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        return chatClient.streamChat(request, tokenConsumer);
    }
}
