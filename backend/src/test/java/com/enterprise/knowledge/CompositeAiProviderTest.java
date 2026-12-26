package com.enterprise.knowledge;

import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiProviderConfig;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.CompositeAiModelClient;
import com.enterprise.knowledge.ai.dto.AiDtos.*;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.repository.ApiUsageLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompositeAiProviderTest {

    private HttpServer server;
    private ObjectMapper objectMapper;
    private AiUsageService usageService;

    @BeforeEach
    void setUp() throws Exception {
        objectMapper = new ObjectMapper();
        usageService = new AiUsageService(Mockito.mock(ApiUsageLogRepository.class), new AppProperties());
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.start();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void splitDeepSeekChatAndLocalTestEmbeddingsWorksWithoutCallingEmbeddingsEndpoint() {
        AtomicInteger embeddingsEndpointHits = new AtomicInteger(0);

        server.createContext("/deepseek/v1/embeddings", exchange -> {
            embeddingsEndpointHits.incrementAndGet();
            byte[] err = "{\"error\":\"Not Found\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(404, err.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(err); }
        });

        server.createContext("/deepseek/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(body).contains("\"model\":\"deepseek-flash\"");
            if (body.contains("\"stream\":true")) {
                // Simulate DeepSeek SSE including optional reasoning_content + final usage-only chunk (empty choices)
                String sse = """
                        data: {"choices":[{"delta":{"reasoning_content":"checking sources"}}]}

                        data: {"choices":[{"delta":{"content":"根据 GitLab 手册 [1]，"}}]}

                        data: {"choices":[{"delta":{"content":"实行全员远程办公。"}}]}

                        data: {"choices":[],"usage":{"prompt_tokens":120,"completion_tokens":28,"total_tokens":148}}

                        data: [DONE]
                        """;
                byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
            } else {
                String json = """
                        {
                          "choices": [{"message": {"role": "assistant", "content": "DeepSeek grounded reply [1]"}}],
                          "usage": {"prompt_tokens": 90, "completion_tokens": 20, "total_tokens": 110}
                        }
                        """;
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
            }
        });

        AppProperties.Ai cfg = new AppProperties.Ai();
        cfg.setProvider("auto");
        cfg.setEmbeddingProvider("auto"); // should auto-detect 'deepseek' in baseUrl -> route embeddings to local-test!
        cfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/deepseek/v1");
        cfg.setApiKey("sk-mock-test-key");
        cfg.setChatModel("deepseek-flash");
        cfg.setTimeoutSeconds(5);
        cfg.setMaxRetries(1);

        AiModelClient client = AiProviderConfig.resolveClient(cfg, objectMapper, usageService);
        assertThat(client).isInstanceOf(CompositeAiModelClient.class);
        assertThat(client.providerName()).isEqualTo("openai");
        assertThat(client.isConfigured()).isTrue();
        assertThat(client.chatModelName()).isEqualTo("deepseek-flash");
        assertThat(client.embeddingProviderName()).isEqualTo("local-test");

        // Embeddings MUST run via local-test 384-dim without touching DeepSeek /embeddings (404)
        AiEmbeddingResponse emb = client.embed(List.of("GitLab all-remote policy"));
        assertThat(embeddingsEndpointHits.get()).isZero();
        assertThat(emb.provider()).isEqualTo("local-test");
        assertThat(emb.embeddings()).hasSize(1);
        assertThat(emb.embeddings().get(0)).hasSize(384);

        // Non-streaming chat hits DeepSeek mock cleanly
        AiChatResponse chat = client.chat(new AiChatRequest(List.of(new AiMessage("user", "hi")), true, "hi"));
        assertThat(chat.content()).isEqualTo("DeepSeek grounded reply [1]");
        assertThat(chat.model()).isEqualTo("deepseek-flash");
        assertThat(chat.usage().totalTokens()).isEqualTo(110);

        // Streaming chat handles reasoning_content safely and parses final usage chunk
        List<String> deltas = new ArrayList<>();
        AiChatResponse streamed = client.streamChat(
                new AiChatRequest(List.of(new AiMessage("user", "GitLab remote")), true, "GitLab remote"),
                deltas::add);
        assertThat(deltas).containsExactly("根据 GitLab 手册 [1]，", "实行全员远程办公。");
        assertThat(streamed.content()).isEqualTo("根据 GitLab 手册 [1]，实行全员远程办公。");
        assertThat(streamed.usage().promptTokens()).isEqualTo(120);
        assertThat(streamed.usage().completionTokens()).isEqualTo(28);
        assertThat(streamed.usage().totalTokens()).isEqualTo(148);
    }

    @Test
    void autoProviderFallsBackToLocalTestWithoutKeyWhileExplicitOpenAiFailsFast() {
        // 1. AI_PROVIDER=auto without API key -> transparent local-test fallback (aiConfigured=false)
        AppProperties.Ai autoNoKey = new AppProperties.Ai();
        autoNoKey.setProvider("auto");
        autoNoKey.setEmbeddingProvider("local-test");
        autoNoKey.setApiKey("");

        AiModelClient autoClient = AiProviderConfig.resolveClient(autoNoKey, objectMapper, usageService);
        assertThat(autoClient.providerName()).isEqualTo("local-test");
        assertThat(autoClient.embeddingProviderName()).isEqualTo("local-test");
        assertThat(autoClient.isConfigured()).isFalse();

        // 2. AI_PROVIDER=openai without API key -> strict 503 AI_NOT_CONFIGURED (never silently fakes)
        AppProperties.Ai explicitNoKey = new AppProperties.Ai();
        explicitNoKey.setProvider("openai");
        explicitNoKey.setEmbeddingProvider("local-test");
        explicitNoKey.setApiKey("");

        AiModelClient strictClient = AiProviderConfig.resolveClient(explicitNoKey, objectMapper, usageService);
        assertThat(strictClient.providerName()).isEqualTo("openai");
        assertThat(strictClient.isConfigured()).isFalse();
        assertThat(strictClient.embeddingProviderName()).isEqualTo("local-test");
        assertThatThrownBy(() -> strictClient.chat(new AiChatRequest(List.of(new AiMessage("user", "hi")), true, "hi")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("AI_NOT_CONFIGURED"));
    }
}
