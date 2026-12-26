package com.enterprise.knowledge.ai;

import com.enterprise.knowledge.ai.dto.AiDtos.*;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

/**
 * Production OpenAI-compatible HTTP client supporting OpenAI, DeepSeek, Qwen/DashScope,
 * OpenRouter, OneAPI, etc. Enforces strict API key validation, timeout control,
 * bounded exponential backoff retries on transient 429/5xx/timeouts, and real SSE streaming.
 */
public class OpenAiCompatibleAiClient implements AiModelClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleAiClient.class);

    private final AppProperties.Ai config;
    private final ObjectMapper objectMapper;
    private final AiUsageService usageService;
    private final HttpClient httpClient;

    public OpenAiCompatibleAiClient(AppProperties.Ai config,
                                    ObjectMapper objectMapper,
                                    AiUsageService usageService) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.usageService = usageService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(1, config.getTimeoutSeconds())))
                .build();
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    public boolean isConfigured() {
        String key = config.getApiKey();
        return key != null && !key.isBlank() && !key.startsWith("replace-with-");
    }

    @Override
    public String chatModelName() {
        return config.getChatModel();
    }

    @Override
    public String embeddingModelName() {
        return config.getEmbeddingModel();
    }

    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        ensureConfigured();
        if (texts == null || texts.isEmpty()) {
            return new AiEmbeddingResponse(List.of(), providerName(), embeddingModelName(), TokenUsage.zero(), 0L);
        }
        long start = System.currentTimeMillis();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", config.getEmbeddingModel());
        payload.put("input", texts);

        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/embeddings";
        String responseBody = executeWithRetry(endpoint, payload, "embeddings");
        long latency = System.currentTimeMillis() - start;

        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode dataNode = root.path("data");
            List<double[]> vectors = new ArrayList<>();
            if (dataNode.isArray()) {
                List<JsonNode> items = new ArrayList<>();
                dataNode.forEach(items::add);
                items.sort(Comparator.comparingInt(n -> n.path("index").asInt(0)));
                for (JsonNode item : items) {
                    JsonNode emb = item.path("embedding");
                    double[] vec = new double[emb.size()];
                    for (int i = 0; i < emb.size(); i++) {
                        vec[i] = emb.get(i).asDouble();
                    }
                    vectors.add(vec);
                }
            }
            int promptTokens = root.path("usage").path("prompt_tokens").asInt(
                    texts.stream().mapToInt(usageService::estimateTokens).sum());
            int totalTokens = root.path("usage").path("total_tokens").asInt(promptTokens);
            BigDecimal cost = usageService.estimateEmbeddingCost(totalTokens);
            return new AiEmbeddingResponse(
                    vectors,
                    providerName(),
                    config.getEmbeddingModel(),
                    new TokenUsage(promptTokens, 0, totalTokens, cost),
                    latency
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "Failed to parse embedding response", e);
        }
    }

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        ensureConfigured();
        long start = System.currentTimeMillis();
        Map<String, Object> payload = buildChatPayload(request, false);
        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/chat/completions";
        String responseBody = executeWithRetry(endpoint, payload, "chat");
        long latency = System.currentTimeMillis() - start;

        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            int estimatedPrompt = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
            int promptTokens = root.path("usage").path("prompt_tokens").asInt(estimatedPrompt);
            int completionTokens = root.path("usage").path("completion_tokens").asInt(usageService.estimateTokens(content));
            int totalTokens = root.path("usage").path("total_tokens").asInt(promptTokens + completionTokens);
            BigDecimal cost = usageService.estimateChatCost(promptTokens, completionTokens);
            return new AiChatResponse(
                    content,
                    providerName(),
                    config.getChatModel(),
                    new TokenUsage(promptTokens, completionTokens, totalTokens, cost),
                    latency
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "Failed to parse chat completion response", e);
        }
    }

    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        ensureConfigured();
        long start = System.currentTimeMillis();
        Map<String, Object> payload = buildChatPayload(request, true);
        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/chat/completions";
        String jsonBody = toJson(payload);

        int maxAttempts = Math.max(1, config.getMaxRetries() + 1);
        Exception lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest httpRequest = buildPostRequest(endpoint, jsonBody, "text/event-stream");
                HttpResponse<InputStream> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return consumeSseStream(response.body(), request, tokenConsumer, start);
                }
                String errBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                if (isRetryableStatus(status) && attempt < maxAttempts) {
                    log.warn("OpenAI stream returned HTTP {} on attempt {}/{}; retrying", status, attempt, maxAttempts);
                    sleepBackoff(attempt);
                    continue;
                }
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider stream returned HTTP " + status + ": " + truncate(errBody, 300), null);
            } catch (HttpTimeoutException e) {
                lastException = e;
                if (attempt < maxAttempts) {
                    log.warn("OpenAI stream timed out on attempt {}/{}; retrying", attempt, maxAttempts);
                    sleepBackoff(attempt);
                    continue;
                }
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_PROVIDER_ERROR",
                        "AI provider stream timed out after " + config.getTimeoutSeconds() + "s", null, e);
            } catch (IOException e) {
                lastException = e;
                if (attempt < maxAttempts) {
                    sleepBackoff(attempt);
                    continue;
                }
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider network error: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI stream request interrupted", e);
            }
        }
        throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider stream failed after retries", lastException);
    }

    private AiChatResponse consumeSseStream(InputStream inputStream,
                                            AiChatRequest request,
                                            Consumer<String> tokenConsumer,
                                            long start) throws IOException {
        StringBuilder fullContent = new StringBuilder();
        int promptTokens = -1;
        int completionTokens = -1;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty() || "[DONE]".equals(data)) {
                    continue;
                }
                JsonNode node = objectMapper.readTree(data);
                JsonNode delta = node.path("choices").path(0).path("delta").path("content");
                if (!delta.isMissingNode() && !delta.isNull()) {
                    String token = delta.asText("");
                    if (!token.isEmpty()) {
                        fullContent.append(token);
                        if (tokenConsumer != null) {
                            tokenConsumer.accept(token);
                        }
                    }
                }
                if (node.has("usage") && !node.path("usage").isNull()) {
                    promptTokens = node.path("usage").path("prompt_tokens").asInt(promptTokens);
                    completionTokens = node.path("usage").path("completion_tokens").asInt(completionTokens);
                }
            }
        }

        String text = fullContent.toString();
        if (promptTokens < 0) {
            promptTokens = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
        }
        if (completionTokens < 0) {
            completionTokens = usageService.estimateTokens(text);
        }
        int totalTokens = promptTokens + completionTokens;
        BigDecimal cost = usageService.estimateChatCost(promptTokens, completionTokens);
        return new AiChatResponse(
                text,
                providerName(),
                config.getChatModel(),
                new TokenUsage(promptTokens, completionTokens, totalTokens, cost),
                System.currentTimeMillis() - start
        );
    }

    private String executeWithRetry(String endpoint, Map<String, Object> payload, String operation) {
        String jsonBody = toJson(payload);
        int maxAttempts = Math.max(1, config.getMaxRetries() + 1);
        Exception lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest request = buildPostRequest(endpoint, jsonBody, "application/json");
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return response.body();
                }
                if (isRetryableStatus(status) && attempt < maxAttempts) {
                    log.warn("OpenAI {} returned HTTP {} on attempt {}/{}; retrying", operation, status, attempt, maxAttempts);
                    sleepBackoff(attempt);
                    continue;
                }
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider " + operation + " returned HTTP " + status + ": " + truncate(response.body(), 300), null);
            } catch (HttpTimeoutException e) {
                lastException = e;
                if (attempt < maxAttempts) {
                    log.warn("OpenAI {} timed out on attempt {}/{}; retrying", operation, attempt, maxAttempts);
                    sleepBackoff(attempt);
                    continue;
                }
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_PROVIDER_ERROR",
                        "AI provider " + operation + " timed out after " + config.getTimeoutSeconds() + "s", null, e);
            } catch (IOException e) {
                lastException = e;
                if (attempt < maxAttempts) {
                    log.warn("OpenAI {} IO error on attempt {}/{}: {}", operation, attempt, maxAttempts, e.getMessage());
                    sleepBackoff(attempt);
                    continue;
                }
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider network error during " + operation + ": " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider request interrupted", e);
            }
        }
        throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider failed after retries", lastException);
    }

    private Map<String, Object> buildChatPayload(AiChatRequest request, boolean stream) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", config.getChatModel());
        payload.put("temperature", request.temperature());
        payload.put("max_tokens", request.maxTokens());
        payload.put("stream", stream);
        if (stream) {
            payload.put("stream_options", Map.of("include_usage", true));
        }
        List<Map<String, String>> messages = request.messages().stream()
                .map(m -> Map.of("role", m.role(), "content", m.content()))
                .toList();
        payload.put("messages", messages);
        return payload;
    }

    private HttpRequest buildPostRequest(String endpoint, String jsonBody, String accept) {
        return HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(1, config.getTimeoutSeconds())))
                .header("Authorization", "Bearer " + config.getApiKey().trim())
                .header("Content-Type", "application/json")
                .header("Accept", accept)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw DomainExceptions.aiNotConfigured(
                    "AI provider '" + providerName() + "' requires a valid AI_API_KEY environment variable. "
                            + "Set AI_API_KEY (and optionally AI_BASE_URL / AI_CHAT_MODEL) or explicitly configure AI_PROVIDER=local-test for offline preview."
            );
        }
    }

    private boolean isRetryableStatus(int status) {
        return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    private void sleepBackoff(int attempt) {
        long delayMs = Math.max(10L, config.getRetryBackoffMs()) * (1L << Math.min(attempt - 1, 5));
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String normalizeBaseUrl(String baseUrl) {
        String trimmed = baseUrl == null ? "https://api.openai.com/v1" : baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize AI payload", e);
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
