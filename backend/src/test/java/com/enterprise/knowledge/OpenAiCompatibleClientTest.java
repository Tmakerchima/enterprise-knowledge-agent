package com.enterprise.knowledge;

import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.OpenAiCompatibleAiClient;
import com.enterprise.knowledge.ai.dto.AiDtos.*;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.config.AppProperties;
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

import static org.assertj.core.api.Assertions.*;

class OpenAiCompatibleClientTest {

    private HttpServer server;
    private ObjectMapper objectMapper;
    private AiUsageService usageService;

    @BeforeEach
    void setUp() throws Exception {
        objectMapper = new ObjectMapper();
        AppProperties props = new AppProperties();
        usageService = new AiUsageService(Mockito.mock(com.enterprise.knowledge.repository.ApiUsageLogRepository.class), props);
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
    void missingApiKeyThrowsClearAiNotConfiguredError() {
        AppProperties.Ai cfg = new AppProperties.Ai();
        cfg.setApiKey("");
        OpenAiCompatibleAiClient client = new OpenAiCompatibleAiClient(cfg, objectMapper, usageService);

        assertThat(client.isConfigured()).isFalse();
        assertThatThrownBy(() -> client.chat(new AiChatRequest(List.of(new AiMessage("user", "hi")), true, "hi")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getCode()).isEqualTo("AI_NOT_CONFIGURED");
                    assertThat(apiEx.getStatus().value()).isEqualTo(503);
                });
    }

    @Test
    void successfulEmbeddingsAndChatCompletionAndStreaming() {
        server.createContext("/v1/embeddings", exchange -> {
            String json = """
                    {
                      "data": [{"index": 0, "embedding": [0.5, 0.5, 0.7071]}],
                      "usage": {"prompt_tokens": 12, "total_tokens": 12}
                    }
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.createContext("/v1/chat/completions", exchange -> {
            String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (reqBody.contains("\"stream\":true")) {
                String sse = """
                        data: {"choices":[{"delta":{"content":"一线城市"}}]}

                        data: {"choices":[{"delta":{"content":"650元/晚 [1]"}}]}

                        data: [DONE]
                        """;
                byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } else {
                String json = """
                        {
                          "choices": [{"message": {"role": "assistant", "content": "一线城市住宿标准650元/晚 [1]"}}],
                          "usage": {"prompt_tokens": 100, "completion_tokens": 25, "total_tokens": 125}
                        }
                        """;
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        OpenAiCompatibleAiClient client = buildClient(2, 1, 20);
        AiEmbeddingResponse emb = client.embed(List.of("差旅标准"));
        assertThat(emb.embeddings()).hasSize(1);
        assertThat(emb.embeddings().get(0)).hasSize(3);
        assertThat(emb.usage().totalTokens()).isEqualTo(12);

        AiChatResponse chat = client.chat(new AiChatRequest(List.of(new AiMessage("user", "住宿标准")), true, "住宿标准"));
        assertThat(chat.content()).contains("650元/晚");
        assertThat(chat.usage().promptTokens()).isEqualTo(100);
        assertThat(chat.usage().completionTokens()).isEqualTo(25);
        assertThat(chat.usage().estimatedCostUsd()).isPositive();

        List<String> tokens = new ArrayList<>();
        AiChatResponse streamed = client.streamChat(
                new AiChatRequest(List.of(new AiMessage("user", "住宿标准")), true, "住宿标准"),
                tokens::add);
        assertThat(tokens).containsExactly("一线城市", "650元/晚 [1]");
        assertThat(streamed.content()).isEqualTo("一线城市650元/晚 [1]");
    }

    @Test
    void streamChatForwardsReasoningContentWithoutPollutingFinalAnswer() {
        server.createContext("/reasoning/chat/completions", exchange -> {
            String sse = """
                    data: {"choices":[{"delta":{"reasoning_content":"先核对差旅政策"}}]}

                    data: {"choices":[{"delta":{"reasoning_content":"中的一线城市住宿上限"}}]}

                    data: {"choices":[{"delta":{"content":"一线城市"}}]}

                    data: {"choices":[{"delta":{"content":"住宿标准为650元/晚 [1]"}}]}

                    data: {"choices":[],"usage":{"prompt_tokens":80,"completion_tokens":30,"total_tokens":110}}

                    data: [DONE]
                    """;
            byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        AppProperties.Ai cfg = new AppProperties.Ai();
        cfg.setApiKey("sk-test-valid-key");
        cfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/reasoning");
        cfg.setChatModel("deepseek-reasoner");
        cfg.setTimeoutSeconds(3);
        cfg.setMaxRetries(0);
        OpenAiCompatibleAiClient client = new OpenAiCompatibleAiClient(cfg, objectMapper, usageService);

        List<String> tokens = new ArrayList<>();
        List<String> reasoning = new ArrayList<>();
        AiChatResponse response = client.streamChat(
                new AiChatRequest(List.of(new AiMessage("user", "一线城市住宿上限？")), true, "一线城市住宿上限？"),
                tokens::add,
                reasoning::add
        );

        assertThat(reasoning).containsExactly("先核对差旅政策", "中的一线城市住宿上限");
        assertThat(tokens).containsExactly("一线城市", "住宿标准为650元/晚 [1]");
        assertThat(response.content()).isEqualTo("一线城市住宿标准为650元/晚 [1]");
        assertThat(response.content()).doesNotContain("先核对差旅政策");
        assertThat(response.usage().totalTokens()).isEqualTo(110);
    }

    @Test
    void retriesOnTransient500And429AndFailsCleanlyOnTimeout() {
        AtomicInteger callCount = new AtomicInteger(0);
        server.createContext("/v1/chat/completions", exchange -> {
            int n = callCount.incrementAndGet();
            if (n == 1) {
                byte[] err = "{\"error\":\"upstream busy\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, err.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(err); }
                return;
            }
            if (n == 2) {
                byte[] err = "{\"error\":\"rate limited\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(429, err.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(err); }
                return;
            }
            String ok = """
                    {"choices":[{"message":{"content":"Recovered after retries"}}],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}
                    """;
            byte[] bytes = ok.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        });

        OpenAiCompatibleAiClient retryClient = buildClient(2, 2, 15);
        AiChatResponse res = retryClient.chat(new AiChatRequest(List.of(new AiMessage("user", "retry test")), true, "retry test"));
        assertThat(res.content()).isEqualTo("Recovered after retries");
        assertThat(callCount.get()).isEqualTo(3);

        // Timeout test on slow endpoint
        server.createContext("/slow/chat/completions", exchange -> {
            try {
                Thread.sleep(2500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        AppProperties.Ai slowCfg = new AppProperties.Ai();
        slowCfg.setApiKey("sk-test-key");
        slowCfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/slow");
        slowCfg.setTimeoutSeconds(1);
        slowCfg.setMaxRetries(0);
        slowCfg.setRetryBackoffMs(10);
        OpenAiCompatibleAiClient slowClient = new OpenAiCompatibleAiClient(slowCfg, objectMapper, usageService);

        assertThatThrownBy(() -> slowClient.chat(new AiChatRequest(List.of(new AiMessage("user", "timeout")), true, "timeout")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus().value()).isEqualTo(504));
    }

    private OpenAiCompatibleAiClient buildClient(int timeoutSeconds, int maxRetries, long backoffMs) {
        AppProperties.Ai cfg = new AppProperties.Ai();
        cfg.setApiKey("sk-test-valid-key");
        cfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
        cfg.setChatModel("gpt-4o-mini");
        cfg.setEmbeddingModel("text-embedding-3-small");
        cfg.setTimeoutSeconds(timeoutSeconds);
        cfg.setMaxRetries(maxRetries);
        cfg.setRetryBackoffMs(backoffMs);
        return new OpenAiCompatibleAiClient(cfg, objectMapper, usageService);
    }
}
