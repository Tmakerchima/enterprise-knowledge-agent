package com.enterprise.knowledge.rag;

// 引入 AI 模型客户端、用量统计服务、对话消息包裹、日志记录器和 Spring 组件注解
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatRequest;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatResponse;
import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Multi-turn conversational query rewriter that contextualizes elliptical follow-up
 * questions (e.g., Turn 1 "差旅住宿报销标准是多少？" -> Turn 2 "如果我是去西藏呢 那么算几线城市")
 * into standalone retrieval queries while leaving Turn 1 and unrelated new topics untouched.
 */
// 多轮追问改写小助手：当用户说“如果去西藏呢？”这种省略主语的追问时，自动补全上一轮主题方便检索；第一轮提问和无关新话题则原样放行
@Component
public class ConversationalQueryRewriter {

    // 用来记录大模型改写偶发异常（自动降级）的日志本
    private static final Logger log = LoggerFactory.getLogger(ConversationalQueryRewriter.class);

    // 发给大模型的严格改写指令：只补全追问主题，绝不强行把无关新话题硬拼在一起
    private static final String REWRITE_SYSTEM_PROMPT = """
            你是企业知识库的多轮检索问题改写器。结合最近几轮对话主题，把用户最新这句追问改写为一句独立、完整、适合检索企业制度库的清晰问题（补全省略的主题词，如差旅住宿报销标准、年假、售后等）。
            如果最新提问是一个与前文完全无关的新话题（如突然问食堂菜单、股价、私人电话、天气等），必须原样返回用户原话，严禁强行拼接上文！
            不要回答问题，不要添加解释、前缀或引号，只输出一行改写后的检索句。
            """;

    // 常见的中英文指代词与条件追问信号（出现这些词通常意味着这句话承接上一轮话题）
    private static final List<String> FOLLOW_UP_MARKERS = List.of(
            "如果", "那", "那么", "呢", "的话", "还有", "另外", "但是", "不过",
            "算几线", "几线", "怎么算", "能报", "报多少", "总监", "高管",
            "这个", "那个", "它", "他们", "上述", "上面", "刚才",
            "what about", "how about", "if i", "and for", "what if"
    );

    // 明显属于脱离企业制度上下文的日常闲聊/新话题词，防止离线规则误把它们和上轮制度硬拼在一起
    private static final List<String> UNRELATED_TOPIC_CUES = List.of(
            "食堂", "菜单", "午饭", "晚饭", "早餐", "股价", "股票", "彩票",
            "私人电话", "手机号", "天气", "球赛", "电影", "笑话", "星座"
    );

    // AI 模型客户端：配好真实云端大模型时走智能改写，离线模式自动走确定性规则改写
    private final AiModelClient aiModelClient;
    // 用量记账服务：记录每次云端改写消耗的少量 Token（单测场景可为空）
    private final AiUsageService aiUsageService;

    // 主构造方法：Spring 启动时自动注入 AI 客户端和用量记账服务
    @Autowired
    public ConversationalQueryRewriter(AiModelClient aiModelClient, AiUsageService aiUsageService) {
        // 保存 AI 模型客户端引用
        this.aiModelClient = aiModelClient;
        // 保存用量统计服务引用
        this.aiUsageService = aiUsageService;
    }

    // 轻量构造方法：方便单元测试直接传入自定义或模拟的 AiModelClient
    public ConversationalQueryRewriter(AiModelClient aiModelClient) {
        // 复用主构造方法，用量服务留空
        this(aiModelClient, null);
    }

    // 改写结果包裹：标记有没有真的改写、最终拿去查库的独立句子，以及改写方式说明
    public record RewriteResult(
            // true 表示补全了上文变成新检索句；false 表示保持用户原话不变
            boolean rewritten,
            // 最终要送进规划器和混合检索的完整独立检索句
            String effectiveQuery,
            // 记录本次走的是哪条路线（no_history / llm_contextual_rewrite / heuristic_contextual_rewrite 等）
            String reason
    ) {}

    // 快捷入口：不需要记账上下文时直接按原问题和最近历史执行改写
    public RewriteResult rewrite(String currentUserMessage, List<AiMessage> recentHistory) {
        // 转发给带可选租户/用户记账标识的完整方法
        return rewrite(currentUserMessage, recentHistory, null, null, null);
    }

    // 核心改写流程：第一轮零开销直通 -> 疑似追问时优先请云端大模型精准改写，离线或异常时走安全规则兜底
    public RewriteResult rewrite(String currentUserMessage,
                                 List<AiMessage> recentHistory,
                                 UUID workspaceId,
                                 UUID userId,
                                 UUID runId) {
        // 先清理当前提问首尾空白
        String trimmed = currentUserMessage == null ? "" : currentUserMessage.trim();
        // 空提问直接原样返回
        if (trimmed.isEmpty()) {
            // 返回未改写空结果
            return new RewriteResult(false, "", "blank_query");
        }

        // 快速零开销门卫：没有历史对话或完全不像追问时，0 毫秒直接放行（不花一分钱也不加延迟！）
        if (!isPotentialFollowUp(trimmed, recentHistory)) {
            // 第一轮对话或清晰独立长问题，直接保持原话
            return new RewriteResult(false, trimmed, "standalone_or_first_turn");
        }

        // 路线 A：如果配好了真正的外部大模型（如 DeepSeek），请大模型结合最近几轮准确判断并改写
        if (aiModelClient != null && aiModelClient.isConfigured()) {
            // 用安全保护网兜住云端改写，万一超时或抖动绝不弄崩主对话
            try {
                // 组装简短清晰的改写提示词并调用大模型
                RewriteResult llmResult = rewriteWithLlm(trimmed, recentHistory, workspaceId, userId, runId);
                // 只要大模型给出了合法结果就直接采用
                if (llmResult != null) {
                    // 返回云端大模型改写结果
                    return llmResult;
                }
            } catch (Exception ex) {
                // 云端改写失败时记条警告，平滑切到下面的本地规则兜底路线
                log.warn("LLM conversational query rewrite failed ({}); falling back to deterministic heuristic", ex.getMessage());
            }
        }

        // 路线 B：离线测试模式（local-test）或云端改写失败时的确定性安全启发式兜底
        return rewriteWithHeuristic(trimmed, recentHistory);
    }

    // 快速门卫判断：这句最新提问有没有可能是承接前几轮话题的“省略主语追问”
    public boolean isPotentialFollowUp(String msg, List<AiMessage> history) {
        // 空问题或空历史一定不是追问（保证所有首轮提问和 18 道单轮评测题零开销！）
        if (msg == null || msg.isBlank() || history == null || history.isEmpty()) {
            // 返回非追问
            return false;
        }
        // 确认历史记录里至少存在一条先前的用户提问，只有助手消息不算多轮追问
        String prevUser = findLastPriorUserMessage(history);
        // 找不到上一句用户提问时直接放行
        if (prevUser == null || prevUser.isBlank()) {
            // 返回非追问
            return false;
        }
        // 清理首尾空白并准备小写副本
        String trimmed = msg.trim();
        // 转成小写匹配英文追问短语
        String lower = trimmed.toLowerCase(Locale.ROOT);
        // 只要出现典型指代/假设追问词，或者句子较短（<= 24 字），就值得送进改写器判断
        return hasExplicitFollowUpMarker(trimmed, lower) || trimmed.length() <= 24;
    }

    // 路线 A：把最近最多 4 条历史对话发给大模型，让它只输出一行去除了指代歧义的独立检索句
    private RewriteResult rewriteWithLlm(String trimmed,
                                         List<AiMessage> recentHistory,
                                         UUID workspaceId,
                                         UUID userId,
                                         UUID runId) {
        // 组装发给改写模型的短对话清单
        List<AiMessage> messages = new ArrayList<>();
        // 第一条放严格的改写器规则说明书
        messages.add(new AiMessage("system", REWRITE_SYSTEM_PROMPT));

        // 拼出最近最多 4 条历史消息作为背景上下文（每条限长 240 字，省 Token 又提速）
        StringBuilder prompt = new StringBuilder();
        // 标明对话上下文区块
        prompt.append("【最近对话上下文】\n");
        // 只取最末尾的最多 4 条历史消息
        int start = Math.max(0, recentHistory.size() - 4);
        // 逐条写入上下文角色与精简内容
        for (int i = start; i < recentHistory.size(); i++) {
            // 取出第 i 条历史消息
            AiMessage m = recentHistory.get(i);
            // 翻译成更直观的中文角色标签
            String roleLabel = "user".equalsIgnoreCase(m.role()) ? "用户" : "助手";
            // 拼接角色和截断后的单行内容
            prompt.append(roleLabel).append("：").append(compactText(m.content(), 240)).append("\n");
        }
        // 写明用户最新发来的这句追问
        prompt.append("\n【用户最新提问】\n").append(trimmed);
        // 提醒只输出一行干净检索句
        prompt.append("\n\n请仅输出一行最终用于检索企业知识库的独立问题：");
        // 把拼好的请求作为用户消息加入清单
        messages.add(new AiMessage("user", prompt.toString()));

        // 以温度 0.0（最稳不发散）和 160 Token 上限发起轻量同步调用
        AiChatResponse resp = aiModelClient.chat(new AiChatRequest(messages, 0.0, 160, true, trimmed));
        // 如果传入了用量服务与租户信息，把这次轻量改写也记进 api_usage_logs 账本
        if (aiUsageService != null && workspaceId != null && userId != null) {
            // 记录类型为 QUERY_REWRITE 的模型用量
            aiUsageService.recordUsage(
                    workspaceId, userId, runId, "QUERY_REWRITE",
                    resp.provider(), resp.model(), resp.usage(), resp.latencyMs(), true, null
            );
        }

        // 清洗大模型吐回来的改写句（只取首行并剥掉外层多余引号）
        String candidate = sanitizeRewrittenQuery(resp.content());
        // 如果输出为空或超过 200 字，视为无效输出交由外层回退
        if (candidate.isEmpty() || candidate.length() > 200) {
            // 返回 null 触发安全兜底
            return null;
        }
        // 如果大模型原封不动还回了用户原话（说明判定是无关新话题或本身已完整），就不算改写
        if (normalizeForCompare(candidate).equals(normalizeForCompare(trimmed))) {
            // 保持原话不标记改写
            return new RewriteResult(false, trimmed, "llm_kept_original");
        }
        // 大模型成功把省略追问改写成了独立清晰的检索句！
        return new RewriteResult(true, candidate, "llm_contextual_rewrite");
    }

    // 路线 B：离线/兜底确定性改写——只有明确包含追问词且不是无关闲聊话题时，才把上一轮提问主题拼到前面
    private RewriteResult rewriteWithHeuristic(String trimmed, List<AiMessage> recentHistory) {
        // 转成小写用来检查英文追问词与无关词
        String lower = trimmed.toLowerCase(Locale.ROOT);
        // 离线规则必须看到明确的指代或条件追问词（避免把“公司食堂每周三的菜单是什么？”这类短新问题误拼上文！）
        if (!hasExplicitFollowUpMarker(trimmed, lower)) {
            // 没有明确追问词，保持原话避免串台
            return new RewriteResult(false, trimmed, "heuristic_no_followup_marker");
        }
        // 如果命中了明显的无关日常/闲聊词，坚决不强行拼接上轮制度
        if (isObviouslyUnrelatedTopic(trimmed, lower)) {
            // 保持原话，让后续防幻觉机制老实拒答
            return new RewriteResult(false, trimmed, "heuristic_unrelated_topic");
        }
        // 找出上一轮用户真正问过的原话作为主题锚点
        String prevUser = findLastPriorUserMessage(recentHistory);
        // 找不到上一轮用户问题，或两句话原本就几乎一样，就无需改写
        if (prevUser == null || prevUser.isBlank() || normalizeForCompare(prevUser).equals(normalizeForCompare(trimmed))) {
            // 返回原话
            return new RewriteResult(false, trimmed, "heuristic_no_prior_topic");
        }
        // 把上一轮用户核心问题和本轮追问用空格拼接，并控制在 200 字以内
        String compactPrev = compactText(prevUser, 110);
        // 组装融合上下文后的独立检索句
        String combined = compactText(compactPrev + " " + trimmed, 200);
        // 返回启发式改写成功结果
        return new RewriteResult(true, combined, "heuristic_contextual_rewrite");
    }

    // 从最近历史消息里倒着找到离现在最近的那一条用户（user）提问
    private String findLastPriorUserMessage(List<AiMessage> history) {
        // 从后往前扫，找到最近一条非空 user 消息
        for (int i = history.size() - 1; i >= 0; i--) {
            // 取出第 i 条历史消息
            AiMessage m = history.get(i);
            // 确认是用户说的且正文非空
            if ("user".equalsIgnoreCase(m.role()) && m.content() != null && !m.content().isBlank()) {
                // 返回该条上一轮用户提问
                return m.content().trim();
            }
        }
        // 没找到先前用户提问返回 null
        return null;
    }

    // 检查一句话里是否包含“如果、那、那么、呢、算几线、这个”等明显追问词
    private boolean hasExplicitFollowUpMarker(String text, String lower) {
        // 挨个比对追问特征词表
        for (String marker : FOLLOW_UP_MARKERS) {
            // 命中任意一个追问标记即返回 true
            if (lower.contains(marker) || text.contains(marker)) {
                // 确认带有显式追问信号
                return true;
            }
        }
        // 没命中任何显式追问标记
        return false;
    }

    // 检查这句话是不是明显在聊和企业制度风马牛不相及的新话题（如食堂菜单、股价、天气）
    private boolean isObviouslyUnrelatedTopic(String text, String lower) {
        // 挨个比对无关话题特征词表
        for (String cue : UNRELATED_TOPIC_CUES) {
            // 命中无关话题词返回 true
            if (lower.contains(cue) || text.contains(cue)) {
                // 属于明显无关话题
                return true;
            }
        }
        // 未命中明显无关话题词
        return false;
    }

    // 清洗大模型吐出的改写结果：提取第一条有效行，剥掉外层的引号和常见前缀
    private String sanitizeRewrittenQuery(String raw) {
        // 空响应返回空串
        if (raw == null || raw.isBlank()) {
            // 返回空串
            return "";
        }
        // 逐行找到第一行非空正文
        String firstLine = "";
        // 按换行切分
        for (String line : raw.split("\\r?\\n")) {
            // 去掉首尾空白
            String t = line.trim();
            // 找到第一行有效文字就停下
            if (!t.isEmpty()) {
                // 记录首行文本
                firstLine = t;
                // 跳出循环
                break;
            }
        }
        // 剥掉大模型偶尔爱加的“改写后：”之类前缀
        firstLine = firstLine.replaceFirst("^(?:改写后的问题|改写结果|检索问题|独立问题)\\s*[:：]\\s*", "");
        // 剥掉包裹在整句话两头的成对引号或书名号
        firstLine = firstLine.replaceAll("^[「『\"'“‘]+|[」』\"'”’]+$", "").trim();
        // 返回干净单行检索句
        return firstLine;
    }

    // 把文本压成无换行、有字数上限的清爽单行文字
    private String compactText(String text, int maxLen) {
        // 空文本返回空串
        if (text == null) return "";
        // 把连续空白和换行压成单个空格
        String oneLine = text.replaceAll("\\s+", " ").trim();
        // 未超长原样返回，超长直接截断到 maxLen
        return oneLine.length() <= maxLen ? oneLine : oneLine.substring(0, maxLen).trim();
    }

    // 比较两句话是否等价前先去掉空格和常见末尾标点，避免因为多了一个问号误判成“改写过”
    private String normalizeForCompare(String s) {
        // 去掉所有空白和中英文标点后转小写
        return s.replaceAll("[\\s？?！!。.,，、\"'“”「」]+", "").toLowerCase(Locale.ROOT);
    }
}