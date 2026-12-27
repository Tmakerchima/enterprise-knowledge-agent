package com.enterprise.knowledge.ai;

// 引入 AI 通信模型、异常定义、配置类、JSON 解析器以及 Java 原生 HTTP 客户端工具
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
// 生产级 OpenAI 兼容客户端：能对接 OpenAI、DeepSeek、通义千问等主流云端大模型，支持超时保护、失败重试和打字机流式接收
public class OpenAiCompatibleAiClient implements AiModelClient {

    // 日志记录器，用来打印重试警告等运行线索
    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleAiClient.class);

    // 存放 API 地址、密钥、模型名和超时重试参数的配置对象
    private final AppProperties.Ai config;
    // JSON 序列化与反序列化工具，负责把请求变 JSON、把返回拆字段
    private final ObjectMapper objectMapper;
    // 用量与费用估算服务，用来算每次问答花了多少钱
    private final AiUsageService usageService;
    // Java 自带的底层 HTTP 客户端，用来向云端大模型发网络请求
    private final HttpClient httpClient;

    // 构造函数：注入配置和工具，并按超时时间初始化 HTTP 连接器
    public OpenAiCompatibleAiClient(AppProperties.Ai config,
                                    ObjectMapper objectMapper,
                                    AiUsageService usageService) {
        // 保存 AI 配置对象
        this.config = config;
        // 保存 JSON 读写工具
        this.objectMapper = objectMapper;
        // 保存费用和 Token 计算服务
        this.usageService = usageService;
        // 创建带建连超时保护的 HTTP 客户端（至少 1 秒）
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(1, config.getTimeoutSeconds())))
                .build();
    }

    // 返回供应商类型标识 "openai"（代表 OpenAI 兼容协议）
    @Override
    public String providerName() {
        // 固定返回 openai
        return "openai";
    }

    // 检查是否填好了真正可用的 API 密钥（不能为空也不能是占位假字）
    @Override
    public boolean isConfigured() {
        // 读取配置里的 API 密钥
        String key = config.getApiKey();
        // 必须非空、非空白，且不是示例占位符 replace-with-...
        return key != null && !key.isBlank() && !key.startsWith("replace-with-");
    }

    // 返回当前配置的对话大模型名称（如 deepseek-chat / gpt-4o-mini）
    @Override
    public String chatModelName() {
        // 读取配置中的对话模型名
        return config.getChatModel();
    }

    // 返回当前配置的向量化模型名称
    @Override
    public String embeddingModelName() {
        // 读取配置中的向量模型名
        return config.getEmbeddingModel();
    }

    // 调用云端 /embeddings 接口，把一批文本转成数字向量
    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        // 先检查密钥配好了没，没配直接明确报错
        ensureConfigured();
        // 如果没传文本列表，直接返回空结果省一次网络请求
        if (texts == null || texts.isEmpty()) {
            // 返回空的向量结果与零用量
            return new AiEmbeddingResponse(List.of(), providerName(), embeddingModelName(), TokenUsage.zero(), 0L);
        }
        // 记下开始计时的时间戳
        long start = System.currentTimeMillis();
        // 组装发给大模型的请求体 JSON 字段
        Map<String, Object> payload = new LinkedHashMap<>();
        // 指定要调用的向量模型名
        payload.put("model", config.getEmbeddingModel());
        // 放入要转换的全部文本列表
        payload.put("input", texts);

        // 拼出完整的向量接口 URL
        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/embeddings";
        // 发送 POST 请求并在遇到临时故障时自动退避重试
        String responseBody = executeWithRetry(endpoint, payload, "embeddings");
        // 算出一共耗费了多少毫秒
        long latency = System.currentTimeMillis() - start;

        // 解析云端返回的 JSON 向量数据
        try {
            // 把返回字符串解析成 JSON 树
            JsonNode root = objectMapper.readTree(responseBody);
            // 取出存放每条向量结果的 data 数组
            JsonNode dataNode = root.path("data");
            // 准备列表装解析出来的数字向量
            List<double[]> vectors = new ArrayList<>();
            // 确认 data 确实是数组才开始遍历
            if (dataNode.isArray()) {
                // 先把所有元素收集进临时列表方便按顺序排好
                List<JsonNode> items = new ArrayList<>();
                // 逐个装入临时列表
                dataNode.forEach(items::add);
                // 按接口返回的 index 序号从小到大排好，确保和输入文字一一对应
                items.sort(Comparator.comparingInt(n -> n.path("index").asInt(0)));
                // 把每一项里的数字数组转成 Java 的 double[]
                for (JsonNode item : items) {
                    // 取出这一条的 embedding 浮点数组
                    JsonNode emb = item.path("embedding");
                    // 创建对应长度的向量数组
                    double[] vec = new double[emb.size()];
                    // 把每个维度的浮点数逐个读进来
                    for (int i = 0; i < emb.size(); i++) {
                        // 读取第 i 维数字
                        vec[i] = emb.get(i).asDouble();
                    }
                    // 把这条向量加入结果集
                    vectors.add(vec);
                }
            }
            // 读取云端汇报的输入 Token 数，没返回就自己按字数估一个
            int promptTokens = root.path("usage").path("prompt_tokens").asInt(
                    texts.stream().mapToInt(usageService::estimateTokens).sum());
            // 读取总 Token 数，缺省则等于输入 Token 数
            int totalTokens = root.path("usage").path("total_tokens").asInt(promptTokens);
            // 按单价算出这次向量化大约花了几分钱
            BigDecimal cost = usageService.estimateEmbeddingCost(totalTokens);
            // 打包返回向量列表、模型信息、账单和耗时
            return new AiEmbeddingResponse(
                    vectors,
                    providerName(),
                    config.getEmbeddingModel(),
                    new TokenUsage(promptTokens, 0, totalTokens, cost),
                    latency
            );
        } catch (ApiException e) {
            // 已经包装好的业务异常直接原样抛出
            throw e;
        } catch (Exception e) {
            // JSON 结构异常或解析失败时统一转成上游 AI 报错
            throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "Failed to parse embedding response", e);
        }
    }

    // 调用云端 /chat/completions 接口（非流式），一次性拿回完整回答
    @Override
    public AiChatResponse chat(AiChatRequest request) {
        // 先检查密钥是否已正确配置
        ensureConfigured();
        // 记下开始时间
        long start = System.currentTimeMillis();
        // 构建非流式对话请求体
        Map<String, Object> payload = buildChatPayload(request, false);
        // 拼出对话补全接口的完整网址
        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/chat/completions";
        // 发送请求，遇到限流或 5xx 时自动重试
        String responseBody = executeWithRetry(endpoint, payload, "chat");
        // 计算本次调用耗时
        long latency = System.currentTimeMillis() - start;

        // 解析云端大模型返回的对话 JSON
        try {
            // 把响应内容解析为 JSON 树
            JsonNode root = objectMapper.readTree(responseBody);
            // 从 choices[0].message.content 里取出模型写的回答
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            // 先用本地规则估算一下提示词 Token，方便接口漏报时兜底
            int estimatedPrompt = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
            // 读取云端汇报的提问 Token 数（缺省用本地估算值）
            int promptTokens = root.path("usage").path("prompt_tokens").asInt(estimatedPrompt);
            // 读取云端汇报的回答 Token 数（缺省用本地估算值）
            int completionTokens = root.path("usage").path("completion_tokens").asInt(usageService.estimateTokens(content));
            // 读取或汇总总 Token 数
            int totalTokens = root.path("usage").path("total_tokens").asInt(promptTokens + completionTokens);
            // 计算本次对话估算花费
            BigDecimal cost = usageService.estimateChatCost(promptTokens, completionTokens);
            // 打包返回完整回答与账单
            return new AiChatResponse(
                    content,
                    providerName(),
                    config.getChatModel(),
                    new TokenUsage(promptTokens, completionTokens, totalTokens, cost),
                    latency
            );
        } catch (ApiException e) {
            // 业务异常直接透传
            throw e;
        } catch (Exception e) {
            // 解析出错则抛出清晰的上游服务异常
            throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "Failed to parse chat completion response", e);
        }
    }

    // 调用云端 /chat/completions 流式接口，一边收字一边通过回调推送给前端
    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        // 委托给支持推理思考回调的重载版本（此处不接收思考流）
        return streamChat(request, tokenConsumer, null);
    }

    // 调用云端 /chat/completions 流式接口，同时实时转发回答正文（tokenConsumer）和推理思考过程（reasoningConsumer）
    @Override
    public AiChatResponse streamChat(AiChatRequest request,
                                     Consumer<String> tokenConsumer,
                                     Consumer<String> reasoningConsumer) {
        // 确认 API 密钥已经配好
        ensureConfigured();
        // 记下开始时间
        long start = System.currentTimeMillis();
        // 构建开启 stream=true 的流式请求体
        Map<String, Object> payload = buildChatPayload(request, true);
        // 拼出对话补全接口 URL
        String endpoint = normalizeBaseUrl(config.getBaseUrl()) + "/chat/completions";
        // 把请求体转成 JSON 字符串
        String jsonBody = toJson(payload);

        // 算好最多尝试几次（1 次首试 + 最大重试次数）
        int maxAttempts = Math.max(1, config.getMaxRetries() + 1);
        // 记住最后一次失败的异常，方便彻底失败时带上现场
        Exception lastException = null;

        // 按最大次数循环尝试建流
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            // 发起流式 HTTP 请求并处理各种网络异常
            try {
                // 构造声明接收 SSE 事件流的 POST 请求
                HttpRequest httpRequest = buildPostRequest(endpoint, jsonBody, "text/event-stream");
                // 以输入流方式接收响应，不用等全部生成完
                HttpResponse<InputStream> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
                // 读取 HTTP 状态码
                int status = response.statusCode();
                // 2xx 表示连接成功，立刻开始逐行读出流式文字和推理思考碎片
                if (status >= 200 && status < 300) {
                    // 消费 SSE 数据流并汇总返回最终完整结果
                    return consumeSseStream(response.body(), request, tokenConsumer, reasoningConsumer, start);
                }
                // 非 2xx 时把错误响应体读出来方便排错
                String errBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                // 如果是 429 限流或 5xx 临时错误且还有重试机会，就歇一会儿再试
                if (isRetryableStatus(status) && attempt < maxAttempts) {
                    // 记录一条重试告警日志
                    log.warn("OpenAI stream returned HTTP {} on attempt {}/{}; retrying", status, attempt, maxAttempts);
                    // 指数退避等待一会儿
                    sleepBackoff(attempt);
                    // 进入下一次重试循环
                    continue;
                }
                // 不可重试或次数用光，直接抛出带状态码和摘录的异常
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider stream returned HTTP " + status + ": " + truncate(errBody, 300), null);
            } catch (HttpTimeoutException e) {
                // 记录超时异常
                lastException = e;
                // 还有重试额度就休眠后重试
                if (attempt < maxAttempts) {
                    // 打印流式超时重试日志
                    log.warn("OpenAI stream timed out on attempt {}/{}; retrying", attempt, maxAttempts);
                    // 指数退避等待
                    sleepBackoff(attempt);
                    // 继续下一轮尝试
                    continue;
                }
                // 彻底超时返回 504 网关超时错误
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_PROVIDER_ERROR",
                        "AI provider stream timed out after " + config.getTimeoutSeconds() + "s", null, e);
            } catch (IOException e) {
                // 记录网络断连等 IO 异常
                lastException = e;
                // 还有重试额度就稍等后重试
                if (attempt < maxAttempts) {
                    // 指数退避等待
                    sleepBackoff(attempt);
                    // 继续下一次尝试
                    continue;
                }
                // 重试耗尽后抛出上游网络异常
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider network error: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                // 恢复当前线程的中断标志，礼貌响应取消指令
                Thread.currentThread().interrupt();
                // 抛出流式请求被中断异常
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI stream request interrupted", e);
            }
        }
        // 兜底：跳出循环仍未成功时抛出最终失败异常
        throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider stream failed after retries", lastException);
    }

    // 逐行读取服务器推送的 SSE（data: ...）流，实时把思考碎片和正文碎片分别喂给各自回调函数
    private AiChatResponse consumeSseStream(InputStream inputStream,
                                            AiChatRequest request,
                                            Consumer<String> tokenConsumer,
                                            Consumer<String> reasoningConsumer,
                                            long start) throws IOException {
        // 用缓冲区把流式吐出的所有正文碎片拼成最终完整答案（绝不混入思考草稿）
        StringBuilder fullContent = new StringBuilder();
        // 先用 -1 标记“云端尚未汇报 Token 数”
        int promptTokens = -1;
        // 同样用 -1 标记回答 Token 数尚未收到
        int completionTokens = -1;

        // 用 UTF-8 逐行读取器包住网络流，用完自动关闭释放连接
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            // 用来暂存当前读到的那一行文字
            String line;
            // 只要流还没结束就一行接一行读
            while ((line = reader.readLine()) != null) {
                // SSE 协议里只有以 "data:" 开头的行才带有效数据，其余心跳空行直接跳过
                if (!line.startsWith("data:")) {
                    // 跳过非数据行
                    continue;
                }
                // 切掉前面的 "data:" 前缀并去掉首尾空格
                String data = line.substring(5).trim();
                // 遇到空数据或结束标记 [DONE] 就跳过
                if (data.isEmpty() || "[DONE]".equals(data)) {
                    // 忽略结束或空白事件
                    continue;
                }
                // 解析这一帧 SSE 里的 JSON 数据
                JsonNode node = objectMapper.readTree(data);
                // 取出这一帧里的增量对象 choices[0].delta
                JsonNode deltaObj = node.path("choices").path(0).path("delta");
                // 先检查有没有推理模型的思考草稿字段 reasoning_content（例如 DeepSeek 推理流）
                JsonNode reasoningNode = deltaObj.path("reasoning_content");
                // 只要思考字段非空就单独推给 reasoningConsumer，绝不拼进最终正文 fullContent
                if (!reasoningNode.isMissingNode() && !reasoningNode.isNull()) {
                    // 取出这一小段思考文字
                    String reasoningDelta = reasoningNode.asText("");
                    // 非空且调用方监听了思考流时立刻推送
                    if (!reasoningDelta.isEmpty() && reasoningConsumer != null) {
                        // 实时推送模型推理思考碎片
                        reasoningConsumer.accept(reasoningDelta);
                    }
                }
                // 再取出正式回答的增量吐字字段 delta.content
                JsonNode delta = deltaObj.path("content");
                // 确认这一帧确实带有新的文字碎片
                if (!delta.isMissingNode() && !delta.isNull()) {
                    // 取出这一小段增量文字
                    String token = delta.asText("");
                    // 非空时既拼进总回答，也马上推送给前端打字机
                    if (!token.isEmpty()) {
                        // 追加到完整回答缓存里
                        fullContent.append(token);
                        // 如果调用方注册了回调函数就立刻喂给它
                        if (tokenConsumer != null) {
                            // 推送当前文字碎片
                            tokenConsumer.accept(token);
                        }
                    }
                }
                // 如果最后一帧顺带汇报了真实 Token 用量，就记下来
                if (node.has("usage") && !node.path("usage").isNull()) {
                    // 更新输入 Token 数
                    promptTokens = node.path("usage").path("prompt_tokens").asInt(promptTokens);
                    // 更新回答 Token 数
                    completionTokens = node.path("usage").path("completion_tokens").asInt(completionTokens);
                }
            }
        }

        // 把拼接好的所有碎片变成完整字符串
        String text = fullContent.toString();
        // 如果云端没返回输入 Token 数，就按字数本地估算补上
        if (promptTokens < 0) {
            // 累加所有输入消息的估算 Token 数
            promptTokens = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
        }
        // 如果云端没返回回答 Token 数，也本地估算补上
        if (completionTokens < 0) {
            // 按生成文字长度估算回答 Token 数
            completionTokens = usageService.estimateTokens(text);
        }
        // 算出总 Token 消耗
        int totalTokens = promptTokens + completionTokens;
        // 算出本次流式对话的估算费用
        BigDecimal cost = usageService.estimateChatCost(promptTokens, completionTokens);
        // 打包返回完整回答、模型名、用量账单和总耗时
        return new AiChatResponse(
                text,
                providerName(),
                config.getChatModel(),
                new TokenUsage(promptTokens, completionTokens, totalTokens, cost),
                System.currentTimeMillis() - start
        );
    }

    // 通用的带重试 POST 请求器：专治云端临时抖动、限流（429）和网络超时
    private String executeWithRetry(String endpoint, Map<String, Object> payload, String operation) {
        // 先把请求体 Map 转成 JSON 字符串
        String jsonBody = toJson(payload);
        // 算出总共最多试几次
        int maxAttempts = Math.max(1, config.getMaxRetries() + 1);
        // 保存最近一次失败的异常方便最终报错
        Exception lastException = null;

        // 按次数循环发起请求
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            // 发请求并按错误类型决定重试还是直接报错
            try {
                // 构造 JSON 请求对象
                HttpRequest request = buildPostRequest(endpoint, jsonBody, "application/json");
                // 发送同步 HTTP 请求并以 UTF-8 字符串接收响应
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                // 取出 HTTP 状态码
                int status = response.statusCode();
                // 2xx 表示调用成功，直接把响应正文交回去
                if (status >= 200 && status < 300) {
                    // 返回成功的 JSON 响应字符串
                    return response.body();
                }
                // 碰到 429/5xx 等临时错误并且还能重试时，休眠再战
                if (isRetryableStatus(status) && attempt < maxAttempts) {
                    // 记录重试告警日志
                    log.warn("OpenAI {} returned HTTP {} on attempt {}/{}; retrying", operation, status, attempt, maxAttempts);
                    // 按尝试次数做指数退避等待
                    sleepBackoff(attempt);
                    // 继续下一轮重试
                    continue;
                }
                // 客户端错误或重试用光，立刻抛出清晰的错误详情
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider " + operation + " returned HTTP " + status + ": " + truncate(response.body(), 300), null);
            } catch (HttpTimeoutException e) {
                // 保存超时异常
                lastException = e;
                // 还有重试机会就歇会儿重来
                if (attempt < maxAttempts) {
                    // 记录超时重试日志
                    log.warn("OpenAI {} timed out on attempt {}/{}; retrying", operation, attempt, maxAttempts);
                    // 等待退避时间
                    sleepBackoff(attempt);
                    // 继续下一次尝试
                    continue;
                }
                // 超过最大重试次数后抛出 504 网关超时异常
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "AI_PROVIDER_ERROR",
                        "AI provider " + operation + " timed out after " + config.getTimeoutSeconds() + "s", null, e);
            } catch (IOException e) {
                // 保存网络 IO 异常
                lastException = e;
                // 还有重试机会就稍等重来
                if (attempt < maxAttempts) {
                    // 记录网络抖动重试日志
                    log.warn("OpenAI {} IO error on attempt {}/{}: {}", operation, attempt, maxAttempts, e.getMessage());
                    // 等待退避时间
                    sleepBackoff(attempt);
                    // 继续下一次尝试
                    continue;
                }
                // 最终失败时抛出上游网络异常
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR",
                        "AI provider network error during " + operation + ": " + e.getMessage(), e);
            } catch (InterruptedException e) {
                // 恢复中断状态，不吞掉线程取消信号
                Thread.currentThread().interrupt();
                // 抛出请求被中断异常
                throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider request interrupted", e);
            }
        }
        // 所有尝试都走完仍未成功时抛出最终异常
        throw DomainExceptions.aiUpstream("AI_PROVIDER_ERROR", "AI provider failed after retries", lastException);
    }

    // 按 OpenAI 标准协议组装对话请求的 JSON 字典
    private Map<String, Object> buildChatPayload(AiChatRequest request, boolean stream) {
        // 用有序 Map 保持 JSON 字段整洁好读
        Map<String, Object> payload = new LinkedHashMap<>();
        // 填入对话模型名称
        payload.put("model", config.getChatModel());
        // 填入温度参数（越低越严谨不乱发挥）
        payload.put("temperature", request.temperature());
        // 填入回答最多能写多少 Token
        payload.put("max_tokens", request.maxTokens());
        // 告诉云端是不是要流式边想边吐字
        payload.put("stream", stream);
        // 流式模式下顺便请云端在末尾附带真实 Token 账单
        if (stream) {
            // 设置 stream_options.include_usage=true
            payload.put("stream_options", Map.of("include_usage", true));
        }
        // 把内部消息对象列表转换成 OpenAI 要求的 {role, content} 格式
        List<Map<String, String>> messages = request.messages().stream()
                .map(m -> Map.of("role", m.role(), "content", m.content()))
                .toList();
        // 把整理好的消息数组放进请求体
        payload.put("messages", messages);
        // 返回组装完成的请求体字典
        return payload;
    }

    // 构造一条带 Bearer 身份通行证和超时控制的 HTTP POST 请求
    private HttpRequest buildPostRequest(String endpoint, String jsonBody, String accept) {
        // 使用链式建造器拼装完整请求头和请求体
        return HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(1, config.getTimeoutSeconds())))
                .header("Authorization", "Bearer " + config.getApiKey().trim())
                .header("Content-Type", "application/json")
                .header("Accept", accept)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
    }

    // 每次发外网请求前的门禁安检：没配密钥就直接抛出 AI_NOT_CONFIGURED 提醒管理员
    private void ensureConfigured() {
        // 如果密钥无效就拒绝继续执行
        if (!isConfigured()) {
            // 抛出明确提示如何配置环境变量的异常
            throw DomainExceptions.aiNotConfigured(
                    "AI provider '" + providerName() + "' requires a valid AI_API_KEY environment variable. "
                            + "Set AI_API_KEY (and optionally AI_BASE_URL / AI_CHAT_MODEL) or explicitly configure AI_PROVIDER=local-test for offline preview."
            );
        }
    }

    // 判断这个 HTTP 错误码是不是“过一会儿再试可能会好”的临时故障
    private boolean isRetryableStatus(int status) {
        // 429 限流以及 500/502/503/504 服务器临时忙碌都可以安全重试
        return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    // 指数退避小憩：重试次数越多，每次多歇一倍，避免把对方服务器挤爆
    private void sleepBackoff(int attempt) {
        // 计算等待毫秒数：基础间隔乘以 2 的幂次（封顶 32 倍）
        long delayMs = Math.max(10L, config.getRetryBackoffMs()) * (1L << Math.min(attempt - 1, 5));
        // 让当前线程安静睡一会儿
        try {
            // 执行短暂休眠
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            // 睡觉时如果被叫停，立刻恢复中断状态
            Thread.currentThread().interrupt();
        }
    }

    // 规整接口基础地址：如果没填就用 OpenAI 默认地址，并削掉末尾多余的斜杠
    private String normalizeBaseUrl(String baseUrl) {
        // 空值兜底成官方地址，非空就去掉两头空格
        String trimmed = baseUrl == null ? "https://api.openai.com/v1" : baseUrl.trim();
        // 把末尾多写的斜杠全部去掉，防止拼出双斜杠 //
        while (trimmed.endsWith("/")) {
            // 截掉最后一个斜杠字符
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        // 返回干净的基础 URL
        return trimmed;
    }

    // 把 Java 对象安全序列化成 JSON 字符串
    private String toJson(Object value) {
        // 调用 ObjectMapper 输出 JSON
        try {
            // 序列化为 JSON 字符串
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            // 序列化失败说明内部数据结构异常，立刻抛错
            throw new IllegalStateException("Failed to serialize AI payload", e);
        }
    }

    // 把过长的上游报错正文截短，避免把日志和界面撑爆
    private String truncate(String s, int max) {
        // 空字符串直接返回空串
        if (s == null) return "";
        // 没超长就原样保留，超长就截断加省略号
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}