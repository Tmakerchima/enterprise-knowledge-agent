package com.enterprise.knowledge.agent;

// 引入规划器、智能体 DTO、工具体系、AI 客户端、异常类、工具类、数据库实体/仓库与安全上下文
import com.enterprise.knowledge.agent.AgentPlanner.AgentPlan;
import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.agent.tool.AgentTool;
import com.enterprise.knowledge.agent.tool.AgentTool.ToolContext;
import com.enterprise.knowledge.agent.tool.AgentTool.ToolExecutionResult;
import com.enterprise.knowledge.agent.tool.ToolArgumentValidator;
import com.enterprise.knowledge.agent.tool.ToolRegistry;
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.LocalTestAiClient;
import com.enterprise.knowledge.ai.dto.AiDtos.*;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.common.exception.ToolValidationException;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.*;
import com.enterprise.knowledge.domain.enums.*;
import com.enterprise.knowledge.rag.ConversationalQueryRewriter;
import com.enterprise.knowledge.rag.ConversationalQueryRewriter.RewriteResult;
import com.enterprise.knowledge.rag.PromptBuilder;
import com.enterprise.knowledge.rag.dto.RagDtos.CitationDto;
import com.enterprise.knowledge.rag.dto.RagDtos.RetrievedChunkDto;
import com.enterprise.knowledge.repository.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Production Agent Execution Engine implementing:
 * - Explicit AgentStateMachine transitions
 * - Pre-execution JSON Schema tool validation
 * - Per-step structured execution tracing (agent_step_traces)
 * - Bounded tool timeout & retry with backoff
 * - Cooperative interruption & checkpoint recovery
 * - Human-in-the-loop ADMIN approval gate for sensitive actions
 */
// 生产级智能体总控引擎：管状态机步步推进、工具参数体检、每步轨迹留痕、超时重试、随时中断断点恢复和人工审批门控
@Service
public class AgentExecutionService {

    // 日志记录器，用来记录工具超时重试和意外异常
    private static final Logger log = LoggerFactory.getLogger(AgentExecutionService.class);
    // 匹配回答里是否包含 [1]、[2] 这类引用编号的正则表达式
    private static final Pattern CITATION_REF_PATTERN = Pattern.compile("\\[\\d+]");

    // 严格控制 10 个状态合法流转的状态机列车长
    private final AgentStateMachine stateMachine;
    // 负责读懂用户提问并决定调哪把工具的规划器
    private final AgentPlanner planner;
    // 存放所有已注册工具的工具箱总管
    private final ToolRegistry toolRegistry;
    // 调用工具前逐项核对 JSON Schema 的参数安检员
    private final ToolArgumentValidator argumentValidator;
    // 把系统规矩、历史消息和知识片段拼成提示词的组装器
    private final PromptBuilder promptBuilder;
    // 专门在多轮追问时结合上文补全主题词的对话改写器
    private final ConversationalQueryRewriter queryRewriter;
    // 负责实际生成回答的 AI 模型客户端（支持云端大模型或离线测试模式）
    private final AiModelClient aiModelClient;
    // 负责统计和入账每次 AI 调用 Token 费用的小账房
    private final AiUsageService aiUsageService;
    // 存放超时秒数、重试次数、历史条数等参数的应用配置
    private final AppProperties appProperties;
    // JSON 序列化与反序列化工具
    private final JsonUtils jsonUtils;
    // 做多租户隔离和管理员权限检查的门禁服务
    private final AccessControlService accessControl;

    // 读写对话主表的数据库仓库
    private final ConversationRepository conversationRepository;
    // 读写聊天消息明细表的数据库仓库
    private final MessageRepository messageRepository;
    // 读写智能体运行任务记录表的数据库仓库
    private final AgentRunRepository agentRunRepository;
    // 读写智能体每步执行轨迹表的数据库仓库
    private final AgentStepTraceRepository stepTraceRepository;
    // 读写人工审批申请单表的数据库仓库
    private final ApprovalRequestRepository approvalRequestRepository;
    // 读写员工账号表的数据库仓库（用来反查姓名和邮箱）
    private final UserRepository userRepository;

    // 内存里的实时中断信号旗表：按运行任务 ID 存一只开关，用户点“停止”立刻拉起红旗
    private final ConcurrentHashMap<UUID, AtomicBoolean> activeInterruptFlags = new ConcurrentHashMap<>();
    // 专门用来运行工具并加装超时保护的守护线程池
    private final ExecutorService toolExecutor = Executors.newCachedThreadPool(r -> {
        // 创建带清晰名字的后台守护线程，不阻碍程序退出
        Thread t = new Thread(r, "agent-tool-exec");
        // 设为守护线程
        t.setDaemon(true);
        // 返回线程对象
        return t;
    });

    // 构造函数：一次性注入状态机、工具体系、AI 客户端、配置以及所有相关数据库仓库
    public AgentExecutionService(AgentStateMachine stateMachine,
                                 AgentPlanner planner,
                                 ToolRegistry toolRegistry,
                                 ToolArgumentValidator argumentValidator,
                                 PromptBuilder promptBuilder,
                                 ConversationalQueryRewriter queryRewriter,
                                 AiModelClient aiModelClient,
                                 AiUsageService aiUsageService,
                                 AppProperties appProperties,
                                 JsonUtils jsonUtils,
                                 AccessControlService accessControl,
                                 ConversationRepository conversationRepository,
                                 MessageRepository messageRepository,
                                 AgentRunRepository agentRunRepository,
                                 AgentStepTraceRepository stepTraceRepository,
                                 ApprovalRequestRepository approvalRequestRepository,
                                 UserRepository userRepository) {
        // 保存状态机引用
        this.stateMachine = stateMachine;
        // 保存规划器引用
        this.planner = planner;
        // 保存工具箱引用
        this.toolRegistry = toolRegistry;
        // 保存参数安检员引用
        this.argumentValidator = argumentValidator;
        // 保存提示词组装器引用
        this.promptBuilder = promptBuilder;
        // 保存多轮追问改写器引用
        this.queryRewriter = queryRewriter;
        // 保存 AI 客户端引用
        this.aiModelClient = aiModelClient;
        // 保存用量记账服务引用
        this.aiUsageService = aiUsageService;
        // 保存应用配置引用
        this.appProperties = appProperties;
        // 保存 JSON 工具引用
        this.jsonUtils = jsonUtils;
        // 保存权限门禁服务引用
        this.accessControl = accessControl;
        // 保存对话仓库引用
        this.conversationRepository = conversationRepository;
        // 保存消息仓库引用
        this.messageRepository = messageRepository;
        // 保存运行任务仓库引用
        this.agentRunRepository = agentRunRepository;
        // 保存步骤轨迹仓库引用
        this.stepTraceRepository = stepTraceRepository;
        // 保存审批单仓库引用
        this.approvalRequestRepository = approvalRequestRepository;
        // 保存用户仓库引用
        this.userRepository = userRepository;
    }

    // 执行过程直播回调接口：供 SSE 流式问答实时接收进度状态、细粒度思考步骤、推理流、引用卡片、打字机文字和待审批提醒
    public interface AgentEventListener {
        // 状态机每切到下一站时通知前端更新进度条
        default void onStatus(UUID runId, UUID conversationId, AgentRunState state, String stepName, String message) {}
        // 每个具体执行步骤开始/完成/失败时推送细粒度卡片事件（供 Codex/Antigravity 风格时间线展示）
        default void onStep(UUID runId, UUID conversationId, String stepId, AgentRunState state,
                            String title, String detail, String status, String toolName, Long durationMs) {}
        // 检索完知识库立刻把引用出处卡片推给前端
        default void onCitations(UUID runId, boolean grounded, List<CitationDto> citations) {}
        // 大模型输出深度思考过程（如 DeepSeek reasoning_content）时实时推送给前端
        default void onReasoning(UUID runId, String delta) {}
        // 大模型每生成一小段新字就推给前端打字机展示
        default void onToken(UUID runId, String delta) {}
        // 遇到敏感操作暂停时推送审批卡片提醒
        default void onApprovalRequired(UUID runId, ApprovalRequestDto approval) {}
        // 默认空监听器：非流式同步调用时什么都不用播报
        AgentEventListener NO_OP = new AgentEventListener() {};
    }

    // 断点检查点快照：任务被中断时把做到哪一步、查了哪些资料打包存盘，下次恢复接着干不返工
    public record AgentCheckpoint(
            // 下次恢复时应该直接接着跑的状态机目标站
            AgentRunState resumeTargetState,
            // 已经制定好的作战计划
            AgentPlan plan,
            // 本次使用的检索模式
            RetrievalMode retrievalMode,
            // 本次要求的返回切片数
            int topK,
            // 已经拿到的证据是否扎实
            boolean grounded,
            // 已经检索出来的知识切片列表
            List<RetrievedChunkDto> retrievedChunks,
            // 已经编好号的引用卡片列表
            List<CitationDto> citations,
            // 已经跑完的工具输出摘要
            String toolOutputSummary,
            // 上次停下来的步骤序号
            int lastStepOrder
    ) {}

    // 智能体主运行流水线：从 CREATED 出发，严格经过规划 -> 验参 -> 审批/检索/工具 -> 合成 -> COMPLETED
    public ChatAskResponse executeRun(UserPrincipal principal,
                                      Conversation conversation,
                                      String userMessage,
                                      RetrievalMode requestedMode,
                                      Integer requestedTopK,
                                      UUID requestedWorkspaceId,
                                      String idempotencyKey,
                                      boolean streaming,
                                      AgentEventListener listener) {
        // 没传监听器时用空监听器兜底，避免每次都判断 null
        AgentEventListener cb = listener != null ? listener : AgentEventListener.NO_OP;
        // 先校验用户有没有权访问目标公司范围
        accessControl.resolveTargetWorkspaceScope(principal, requestedWorkspaceId);
        // 记下整次任务起跑的时间戳
        long runStart = System.currentTimeMillis();
        // 没传检索模式默认走混合检索 HYBRID
        RetrievalMode mode = requestedMode != null ? requestedMode : RetrievalMode.HYBRID;
        // 把 topK 限制在 1~20，没填则用配置默认值
        int topK = requestedTopK != null ? Math.max(1, Math.min(20, requestedTopK)) : appProperties.getRag().getDefaultTopK();

        // 在数据库里建一条新的 AgentRun 任务档案，起始状态为 CREATED
        AgentRun run = new AgentRun();
        // 绑定公司租户 ID
        run.setWorkspaceId(principal.workspaceId());
        // 绑定发起员工 ID
        run.setUserId(principal.userId());
        // 绑定所属对话 ID
        run.setConversationId(conversation.getId());
        // 记录本次请求的幂等键
        run.setIdempotencyKey(idempotencyKey);
        // 保存用户提问原话
        run.setQueryText(userMessage);
        // 初始状态设为已创建 CREATED
        run.setState(AgentRunState.CREATED);
        // 初始步骤名记为 created
        run.setCurrentStep("created");
        // 落库保存拿到生成的 runId
        run = agentRunRepository.save(run);

        // 为本次运行挂起一只中断开关旗，放进全局并发映射表里供 /interrupt 随时拨动
        AtomicBoolean interruptFlag = new AtomicBoolean(false);
        // 注册当前任务的实时中断标志
        activeInterruptFlags.put(run.getId(), interruptFlag);
        // 步骤编号计数器，从 0 开始每走一步加 1
        AtomicInteger stepCounter = new AtomicInteger(0);

        // 准备接收检索到的切片、引用、证据判定和工具输出
        List<RetrievedChunkDto> retrievedChunks = new ArrayList<>();
        // 引用卡片列表
        List<CitationDto> citations = new ArrayList<>();
        // 是否已有扎实依据
        boolean grounded = false;
        // 工具产出的摘要文字
        String toolOutputSummary = null;
        // 本次制定的执行计划
        AgentPlan plan = null;

        // 严密包裹整个流水线，出错统一转 FAILED，收尾务必清理内存里的中断标志防泄漏
        try {
            // 提前一次性加载本场对话最近几轮历史消息，供多轮追问改写与最终回答合成共用（避免重复查库）
            List<AiMessage> recentHistory = loadRecentHistory(principal.workspaceId(), conversation.getId(), userMessage);

            // 第一步：PLANNING（结合多轮上下文补全追问，并分析意图制定工具调用方案）
            long planStart = System.currentTimeMillis();
            // 切状态机到 PLANNING 并向前端直播进度
            AgentRunState from = transitionAndSave(run, AgentRunState.PLANNING, "plan_execution", cb, "正在分析意图与规划工具调用...");
            // 推送细粒度“理解问题并规划步骤”开始事件
            cb.onStep(run.getId(), run.getConversationId(), "plan_execution", AgentRunState.PLANNING,
                    "理解问题并规划步骤", "分析提问意图、租户权限范围与候选工具...", "running", null, null);

            // 多轮上下文追问改写：第一轮零开销直通；后续追问自动补全省略主题（如“去西藏算几线”补全差旅标准）
            long rewriteStart = System.currentTimeMillis();
            // 执行多轮对话检索句改写
            RewriteResult rewrite = queryRewriter.rewrite(
                    userMessage, recentHistory, principal.workspaceId(), principal.userId(), run.getId());
            // 取出最终拿去规划与检索的独立句子（原问题 userMessage 依然原封不动保留给前端和对话记录）
            String effectiveQuery = rewrite.effectiveQuery();
            // 如果确实触发了上下文改写，立刻推送“结合上文补全追问”实时步骤并记进历史轨迹
            if (rewrite.rewritten()) {
                // 计算多轮改写耗时毫秒数
                long rewriteLatency = System.currentTimeMillis() - rewriteStart;
                // 向前端实时思考卡片广播补全后的独立检索句
                cb.onStep(run.getId(), run.getConversationId(), "rewrite_query", AgentRunState.PLANNING,
                        "结合上文补全追问", "改写为独立检索句：「" + effectiveQuery + "」",
                        "done", null, rewriteLatency);
                // 写入 rewrite_query 步骤轨迹，确保刷新页面重看历史消息时也能完整还原改写句
                recordTrace(run, stepCounter.incrementAndGet(), AgentRunState.PLANNING, AgentRunState.PLANNING,
                        "rewrite_query", null,
                        Map.of("originalMessage", userMessage, "historyCount", recentHistory.size()),
                        Map.of("rewritten", true, "effectiveQuery", effectiveQuery, "reason", rewrite.reason()),
                        "SUCCEEDED", 0, rewriteLatency, null);
            }

            // 让规划器基于补全后的独立检索句看懂问题并产出主工具与参数方案
            plan = planner.plan(effectiveQuery, mode, topK);
            // 把方案 JSON 存盘方便中断后恢复
            run.setPlanJson(jsonUtils.toJson(plan));
            // 更新任务记录
            agentRunRepository.save(run);
            // 计算意图规划耗时毫秒数
            long planLatency = System.currentTimeMillis() - planStart;
            // 写入规划步骤轨迹
            recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.PLANNING,
                    "plan_execution", plan.primaryTool(),
                    Map.of("message", userMessage, "effectiveQuery", effectiveQuery, "mode", mode.name(), "topK", topK),
                    Map.of("primaryTool", plan.primaryTool(), "alsoRunRagSearch", plan.alsoRunRagSearch(), "rationale", plan.rationale()),
                    "SUCCEEDED", 0, planLatency, null);
            // 推送意图规划完成事件（附选定工具、检索模式与耗时）
            cb.onStep(run.getId(), run.getConversationId(), "plan_execution", AgentRunState.PLANNING,
                    "完成意图规划",
                    "选定工具 " + plan.primaryTool() + "（" + mode.name() + " · TopK=" + topK + "）"
                            + (plan.alsoRunRagSearch() ? "，并联动知识库检索" : ""),
                    "done", plan.primaryTool(), planLatency);

            // 检查点 1：规划刚结束如果用户按了暂停，就存好检查点优雅停下
            if (checkInterrupt(run, interruptFlag)) {
                // 保存检查点并转入 INTERRUPTED 状态返回
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        AgentRunState.PLANNING, plan, mode, topK, false, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 第二步：TOOL_VALIDATION（工具执行前先拿着 JSON Schema 体检表严查参数！）
            long valStart = System.currentTimeMillis();
            // 切状态机到 TOOL_VALIDATION
            AgentRunState fromPlan = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", cb,
                    "正在校验工具参数 Schema (" + plan.primaryTool() + ")...");
            // 从工具箱取出计划要用的主工具
            AgentTool primaryTool = toolRegistry.getRequired(plan.primaryTool());
            // 推送细粒度“校验工具参数”开始事件
            cb.onStep(run.getId(), run.getConversationId(), "validate_tool_arguments", AgentRunState.TOOL_VALIDATION,
                    "校验工具参数", "按 JSON Schema 检查 " + primaryTool.name() + " 输入参数...",
                    "running", primaryTool.name(), null);
            // 运行参数安检员校验参数合法性
            try {
                // 校验必填项、类型、枚举和数值范围
                argumentValidator.validate(primaryTool, plan.toolArguments());
                // 计算参数校验耗时
                long valLatency = System.currentTimeMillis() - valStart;
                // 安检通过，记一笔成功轨迹
                recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(),
                        plan.toolArguments(), Map.of("valid", true, "sensitive", primaryTool.sensitive()),
                        "SUCCEEDED", 0, valLatency, null);
                // 推送工具参数安检通过事件（标明敏感或安全级别）
                cb.onStep(run.getId(), run.getConversationId(), "validate_tool_arguments", AgentRunState.TOOL_VALIDATION,
                        "工具参数安检通过",
                        primaryTool.name() + " 参数合法（" + (primaryTool.sensitive() ? "敏感操作·需人工审批" : "只读安全操作") + "）",
                        "done", primaryTool.name(), valLatency);
            } catch (ToolValidationException ex) {
                // 计算校验失败耗时
                long valLatency = System.currentTimeMillis() - valStart;
                // 推送工具参数校验失败事件让前端时间线标红
                cb.onStep(run.getId(), run.getConversationId(), "validate_tool_arguments", AgentRunState.TOOL_VALIDATION,
                        "工具参数校验失败", ex.getMessage(), "failed", primaryTool.name(), valLatency);
                // 安检不通过，把详细错题本记进轨迹并终止任务，绝不放行坏参数给工具
                recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(),
                        plan.toolArguments(), Map.of("valid", false, "errors", ex.getValidationErrors()),
                        "FAILED", 0, valLatency, ex.getMessage());
                // 标记整次任务失败
                failRun(run, "TOOL_VALIDATION_ERROR", ex.getMessage(), runStart);
                // 向外抛出参数校验异常
                throw ex;
            }

            // 检查点 2：参数校验完如果用户要求暂停，记下下一站（检索或工具执行）优雅停下
            if (checkInterrupt(run, interruptFlag)) {
                // 保存断点快照并转入 INTERRUPTED
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        primaryTool.name().equals("rag_search") ? AgentRunState.RETRIEVING : AgentRunState.TOOL_EXECUTING,
                        plan, mode, topK, false, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 第三步：敏感工具硬闸门——一旦工具标了 sensitive=true，立刻停下来建审批单等人类管理员点头！
            if (primaryTool.sensitive()) {
                // 进入人工审批等待态 AWAITING_APPROVAL 并直接返回待审提示
                return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, runStart, cb);
            }

            // 组装工具执行上下文（带上当前登录员工、会话、任务 ID 和目标公司范围）
            ToolContext toolContext = new ToolContext(principal, conversation.getId(), run.getId(), mode, topK, requestedWorkspaceId);

            // 第四步：RETRIEVING 或 TOOL_EXECUTING（真正跑知识检索或计算器/目录工具）
            if ("rag_search".equals(primaryTool.name())) {
                // 主工具是知识库搜索时，进入 RETRIEVING 状态拉出授权知识切片
                RagStepResult ragRes = executeRagStep(run, primaryTool, toolContext, plan.toolArguments(), stepCounter, cb);
                // 取出命中切片列表
                retrievedChunks = ragRes.chunks();
                // 取出引用卡片列表
                citations = ragRes.citations();
                // 取出是否有扎实证据标志
                grounded = ragRes.grounded();
                // 提前把引用卡片推给前端点亮
                cb.onCitations(run.getId(), grounded, citations);
            } else {
                // 推送细粒度“执行业务工具”开始事件
                cb.onStep(run.getId(), run.getConversationId(), "execute_tool", AgentRunState.TOOL_EXECUTING,
                        "执行业务工具", "正在调用 " + primaryTool.name() + " 进行确定性计算/查询...",
                        "running", primaryTool.name(), null);
                // 主工具是计算器或文档目录时，进入 TOOL_EXECUTING 状态带超时重试跑完它
                ToolExecOutcome toolOutcome;
                // 包裹业务工具执行以便失败时也同步推送失败步骤事件
                try {
                    // 带超时重试执行业务工具
                    toolOutcome = executeToolWithTimeoutAndRetry(
                            run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, cb);
                } catch (Exception ex) {
                    // 工具执行失败时推送 failed 步骤事件避免前端转圈卡死
                    cb.onStep(run.getId(), run.getConversationId(), "execute_tool", AgentRunState.TOOL_EXECUTING,
                            "工具执行失败", ex.getMessage(), "failed", primaryTool.name(), null);
                    // 继续向上抛给外层统一转 FAILED
                    throw ex;
                }
                // 取出工具产出的精准文字总结
                toolOutputSummary = toolOutcome.result().summaryText();
                // 确定性工具计算结果本身天然有据可查
                grounded = true;
                // 推送业务工具执行完成事件（展示单行精简摘要与耗时）
                cb.onStep(run.getId(), run.getConversationId(), "execute_tool", AgentRunState.TOOL_EXECUTING,
                        "工具执行完成", compactStepSummary(toolOutputSummary, 120),
                        "done", primaryTool.name(), toolOutcome.latencyMs());

                // 如果计划要求顺带查制度原文（比如算完差旅预算附上差旅制度引用），就再跑一次 rag_search
                if (plan.alsoRunRagSearch()) {
                    // 记下联动检索开始时间
                    long linkedRagStart = System.currentTimeMillis();
                    // 推送联动知识库检索开始事件
                    cb.onStep(run.getId(), run.getConversationId(), "execute_rag_search", AgentRunState.RETRIEVING,
                            "混合检索企业知识库", "正在通过 PostgreSQL pgvector 语义向量 + BM25 关键词 RRF 融合检索...",
                            "running", "rag_search", null);
                    // 取出知识检索工具
                    AgentTool ragTool = toolRegistry.getRequired("rag_search");
                    // 组装知识检索参数包（使用补全上下文后的独立检索句）
                    Map<String, Object> ragArgs = Map.of("query", effectiveQuery, "mode", mode.name(), "topK", topK);
                    // 同样先过一遍参数安检
                    argumentValidator.validate(ragTool, ragArgs);
                    // 带超时重试跑完补充检索
                    ToolExecutionResult ragResult = runToolWithTimeoutAndRetry(ragTool, toolContext, ragArgs).result();
                    // 提取补充出来的制度切片
                    retrievedChunks = extractRetrievedChunks(ragResult.data());
                    // 提取补充出来的制度引用卡片
                    citations = extractCitations(ragResult.data());
                    // 提取联动检索的最高相似度分和是否有据标志
                    double linkedTopScore = extractDouble(ragResult.data().get("topScore"));
                    // 判断联动检索是否命中高相关证据
                    boolean linkedGrounded = Boolean.TRUE.equals(ragResult.data().get("grounded"));
                    // 推送联动知识库检索完成事件
                    cb.onStep(run.getId(), run.getConversationId(), "execute_rag_search", AgentRunState.RETRIEVING,
                            "知识库检索完成", formatRagStepDetail(retrievedChunks, linkedTopScore, linkedGrounded),
                            "done", "rag_search", System.currentTimeMillis() - linkedRagStart);
                    // 把补充制度引用也推给前端
                    cb.onCitations(run.getId(), true, citations);
                }
            }

            // 检查点 3：资料和工具全跑完、准备让大模型写回答前，再看一眼有没有中断指令
            if (checkInterrupt(run, interruptFlag)) {
                // 把已经拿到的资料和工具输出全存进检查点，恢复时直接跳过检索去写回答！
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        AgentRunState.SYNTHESIZING, plan, mode, topK, grounded, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 第五步：SYNTHESIZING -> COMPLETED（交给大模型结合上文历史与授权证据生成带 [1][2] 引用的最终答案）
            return synthesizeAndComplete(
                    principal, conversation, run, userMessage, retrievedChunks, citations, grounded,
                    toolOutputSummary, recentHistory, stepCounter, runStart, streaming, cb);

        } catch (ApiException ex) {
            // 已知业务异常：如果任务还没落到终点站，补记 FAILED 状态再往外抛
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                // 记录失败原因与耗时
                failRun(run, ex.getCode(), ex.getMessage(), runStart);
            }
            // 原样抛出业务异常
            throw ex;
        } catch (Exception ex) {
            // 未预期的系统异常：记错误日志并把任务标成 FAILED，防止任务永远悬在半空中
            log.error("Agent run {} failed unexpectedly: {}", run.getId(), ex.getMessage(), ex);
            // 若还没到终点站则标记为 FAILED
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                // 记录内部错误详情
                failRun(run, "INTERNAL_ERROR", ex.getMessage(), runStart);
            }
            // 包装成标准 500 业务异常向外抛出
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_ERROR", "Agent execution failed: " + ex.getMessage(), null, ex);
        } finally {
            // 无论成功还是失败，一定从并发 Map 里撤掉本次运行的中断标志旗，避免内存泄漏
            activeInterruptFlags.remove(run.getId());
        }
    }

    /**
     * Cooperative interruption: flags an active or pausable run for interruption and persists checkpoint state.
     */
    // 协作式中断：帮正在跑或暂停中的任务打上中断标记并存下断点快照，随时可以安全恢复
    public AgentRunDetail interruptRun(UserPrincipal principal, UUID runId) {
        // 先按多租户规则找出这条运行任务
        AgentRun run = findAccessibleRun(principal, runId);
        // 普通员工只能中断自己发起的任务，管理员可中断本公司任意任务
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            // 拦截越权中断
            throw DomainExceptions.forbidden("You can only interrupt your own agent runs");
        }
        // 已经跑完（COMPLETED）或已经失败（FAILED）的任务不能再中断
        if (run.getState() == AgentRunState.COMPLETED || run.getState() == AgentRunState.FAILED) {
            // 抛出 409 状态冲突异常
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Cannot interrupt an agent run in terminal state " + run.getState());
        }

        // 在数据库里把中断请求标志置为 true
        run.setInterruptRequested(true);
        // 如果这个任务此刻正好在内存里跑着，立刻拉起实时中断红旗让它尽快停下
        AtomicBoolean flag = activeInterruptFlags.get(runId);
        // 找到活跃标志就马上设为 true
        if (flag != null) {
            // 触发内存中断信号
            flag.set(true);
        }

        // 如果当前状态允许直接切到 INTERRUPTED，立刻保存检查点并完成状态迁移
        if (run.getState() != AgentRunState.INTERRUPTED && stateMachine.isTransitionAllowed(run.getState(), AgentRunState.INTERRUPTED)) {
            // 算好以后恢复时该从哪一站重新起跑（特别注意：等审批中被中断，恢复必须回到 PLANNING 重过审批门！）
            AgentRunState resumeTarget = resolveResumeTarget(run.getState());
            // 尽量复用之前存下的计划，没有就按原问题重算一份
            AgentPlan existingPlan = run.getPlanJson() != null
                    ? jsonUtils.fromJson(run.getPlanJson(), AgentPlan.class)
                    : planner.plan(run.getQueryText(), RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK());
            // 查出当前已经走了几步
            int currentSteps = stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId);
            // 还没存过检查点时，现在补存一份完整的检查点 JSON
            if (run.getCheckpointJson() == null || run.getCheckpointJson().isBlank()) {
                // 打包检查点快照对象
                AgentCheckpoint cp = new AgentCheckpoint(
                        resumeTarget, existingPlan, RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK(),
                        run.isGrounded(), List.of(), parseCitations(run.getCitationsJson()), null, currentSteps);
                // 写入任务实体的检查点字段
                run.setCheckpointJson(jsonUtils.toJson(cp));
            }
            // 通过状态机正式切到 INTERRUPTED
            AgentRunState from = stateMachine.transition(run, AgentRunState.INTERRUPTED, "interrupted_by_user");
            // 落库保存任务状态
            agentRunRepository.save(run);
            // 记一笔“用户协作中断”的步骤轨迹
            recordTrace(run, currentSteps + 1, from, AgentRunState.INTERRUPTED,
                    "cooperative_interrupt", null, Map.of("requestedBy", principal.email()),
                    Map.of("resumeTargetState", resumeTarget.name()), "INTERRUPTED", 0, 0L, null);
        } else {
            // 已经是中断状态时只保存标志即可
            agentRunRepository.save(run);
        }

        // 返回最新任务详情给前端刷新界面
        return toRunDetail(run);
    }

    /**
     * Checkpoint recovery: resumes an INTERRUPTED run from its saved checkpoint state
     * without repeating already completed steps.
     */
    // 断点恢复：把被中断（INTERRUPTED）的任务从上次存下的检查点精准唤醒接着干，不重跑已做完的步骤
    public ChatAskResponse resumeRun(UserPrincipal principal, UUID runId) {
        // 先按多租户权限找出任务记录
        AgentRun run = findAccessibleRun(principal, runId);
        // 普通员工只能恢复自己的任务
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            // 拦截越权恢复
            throw DomainExceptions.forbidden("You can only resume your own agent runs");
        }
        // 只有处在 INTERRUPTED 状态的任务才允许恢复
        if (run.getState() != AgentRunState.INTERRUPTED) {
            // 抛出状态冲突异常
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Only INTERRUPTED runs can be resumed; current state is " + run.getState());
        }

        // 找出关联的所属对话
        Conversation conversation = conversationRepository.findByIdAndWorkspaceId(run.getConversationId(), run.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));

        // 记下恢复起跑时间戳
        long start = System.currentTimeMillis();
        // 从数据库里读回上次存下的检查点快照（万一为空就从 PLANNING 兜底重建）
        AgentCheckpoint checkpoint = run.getCheckpointJson() != null
                ? jsonUtils.fromJson(run.getCheckpointJson(), AgentCheckpoint.class)
                : new AgentCheckpoint(AgentRunState.PLANNING,
                        planner.plan(run.getQueryText(), RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK()),
                        RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK(),
                        false, List.of(), List.of(), null,
                        stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId));

        // 清除中断请求标志，准备重新开跑
        run.setInterruptRequested(false);
        // 步骤编号接着之前的历史步数往后顺延
        AtomicInteger stepCounter = new AtomicInteger(
                stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId));

        // 还原计划、检索模式、topK 和已暂存的检索片段/引用/工具输出
        AgentPlan plan = checkpoint.plan() != null
                ? checkpoint.plan()
                : planner.plan(run.getQueryText(), checkpoint.retrievalMode(), checkpoint.topK());
        // 还原检索模式
        RetrievalMode mode = checkpoint.retrievalMode() != null ? checkpoint.retrievalMode() : RetrievalMode.HYBRID;
        // 还原 topK
        int topK = checkpoint.topK() > 0 ? checkpoint.topK() : appProperties.getRag().getDefaultTopK();

        // 还原已经拿到的切片列表
        List<RetrievedChunkDto> retrievedChunks = checkpoint.retrievedChunks() != null
                ? new ArrayList<>(checkpoint.retrievedChunks()) : new ArrayList<>();
        // 还原已经拿到的引用列表
        List<CitationDto> citations = checkpoint.citations() != null
                ? new ArrayList<>(checkpoint.citations()) : new ArrayList<>();
        // 还原证据标志
        boolean grounded = checkpoint.grounded();
        // 还原工具摘要
        String toolOutputSummary = checkpoint.toolOutputSummary();

        // 重建工具执行上下文
        ToolContext toolContext = new ToolContext(principal, conversation.getId(), run.getId(), mode, topK);

        // 从断点继续往下跑完剩余流程
        try {
            // 确定这次恢复要切往的目标状态站
            AgentRunState target = checkpoint.resumeTargetState() != null
                    ? checkpoint.resumeTargetState() : AgentRunState.SYNTHESIZING;
            // 取出计划里的主工具
            AgentTool primaryTool = toolRegistry.getRequired(plan.primaryTool());

            // 铁血安全底线：绝对禁止任何人通过“先中断再恢复”的歪招绕过敏感工具的人工管理员审批门控！
            if (primaryTool.sensitive()) {
                // 查一查这条任务关联的审批单现在是什么状态
                Optional<ApprovalRequest> existingApproval = approvalRequestRepository
                        .findByWorkspaceIdAndAgentRunId(principal.workspaceId(), run.getId());
                // 如果管理员早就驳回了，绝不放行，直接切到合成并关闭任务告知被拒
                if (existingApproval.isPresent() && existingApproval.get().getStatus() == ApprovalStatus.REJECTED) {
                    // 切到 SYNTHESIZING 写入拒绝结论
                    AgentRunState fromInt = transitionAndSave(run, AgentRunState.SYNTHESIZING, "resume_rejected_approval", AgentEventListener.NO_OP, "审批已驳回");
                    // 拼出明确防绕过说明
                    String rejectedAnswer = "管理员已拒绝执行敏感操作 `" + primaryTool.name() + "`，无法通过恢复绕过审批。";
                    // 记录审批门控生效轨迹
                    recordTrace(run, stepCounter.incrementAndGet(), fromInt, AgentRunState.SYNTHESIZING,
                            "approval_gate_enforced", primaryTool.name(), Map.of("status", "REJECTED"),
                            Map.of("blocked", true), "SUCCEEDED", 0, 1L, null);
                    // 切到 COMPLETED 正式关闭该任务
                    AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "已关闭");
                    // 保存最终拒答
                    run.setFinalAnswer(rejectedAnswer);
                    // 标记明确结论
                    run.setGrounded(true);
                    // 落库保存
                    agentRunRepository.save(run);
                    // 记一笔结束轨迹
                    recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                            "complete_run", null, null, Map.of("approved", false), "SUCCEEDED", 0, 1L, null);
                    // 保存助手回复消息并返回
                    Message msg = persistAssistantMessage(principal.workspaceId(), conversation, run.getId(), rejectedAnswer, true, List.of());
                    // 返回完整响应
                    return buildChatAskResponse(run, msg.getId(), List.of(), toApprovalDto(existingApproval.get()));
                }
                // 如果还没建审批单或者仍处在待审批状态，强制重新走规划->验参->进入 AWAITING_APPROVAL 审批门
                if (existingApproval.isEmpty() || existingApproval.get().getStatus() != ApprovalStatus.APPROVED) {
                    // 先回到 PLANNING
                    AgentRunState fromInt = transitionAndSave(run, AgentRunState.PLANNING, "resume_planning", AgentEventListener.NO_OP, "恢复规划...");
                    // 记录从中断恢复的轨迹
                    recordTrace(run, stepCounter.incrementAndGet(), fromInt, AgentRunState.PLANNING,
                            "resume_from_checkpoint", primaryTool.name(), Map.of("resumedFrom", "INTERRUPTED"),
                            Map.of("approvalRequired", true), "SUCCEEDED", 0, 1L, null);
                    // 再进入 TOOL_VALIDATION 重验敏感工具参数
                    AgentRunState fromPlan = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", AgentEventListener.NO_OP, "校验敏感工具参数...");
                    // 校验参数合格
                    argumentValidator.validate(primaryTool, plan.toolArguments());
                    // 记录校验通过轨迹
                    recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                            "validate_tool_arguments", primaryTool.name(), plan.toolArguments(),
                            Map.of("valid", true, "sensitive", true), "SUCCEEDED", 0, 1L, null);
                    // 重新稳稳落回审批等待大门
                    return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, start, AgentEventListener.NO_OP);
                }
            }

            // 按检查点记录的目标站点精准接续执行（只补跑还没跑完的站点）
            if (target == AgentRunState.PLANNING) {
                // 断点在规划处：从 PLANNING -> TOOL_VALIDATION -> 检索或工具全量补跑
                AgentRunState from = transitionAndSave(run, AgentRunState.PLANNING, "resume_planning", AgentEventListener.NO_OP, "恢复规划...");
                // 记一笔恢复轨迹
                recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.PLANNING,
                        "resume_from_checkpoint", null, Map.of("resumedFrom", "INTERRUPTED"),
                        Map.of("primaryTool", plan.primaryTool()), "SUCCEEDED", 0, 1L, null);

                // 进入参数安检站
                AgentRunState fromP = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", AgentEventListener.NO_OP, "校验工具参数...");
                // 校验主工具参数
                argumentValidator.validate(primaryTool, plan.toolArguments());
                // 记录验参通过轨迹
                recordTrace(run, stepCounter.incrementAndGet(), fromP, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(), plan.toolArguments(), Map.of("valid", true), "SUCCEEDED", 0, 1L, null);

                // 再次兜底拦截敏感工具
                if (primaryTool.sensitive()) {
                    // 送入审批门控
                    return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, start, AgentEventListener.NO_OP);
                }
                // 执行知识检索或确定性工具
                if ("rag_search".equals(primaryTool.name())) {
                    // 跑知识检索步骤
                    RagStepResult ragRes = executeRagStep(run, primaryTool, toolContext, plan.toolArguments(), stepCounter, AgentEventListener.NO_OP);
                    // 存下检索到的切片
                    retrievedChunks = ragRes.chunks();
                    // 存下引用卡片
                    citations = ragRes.citations();
                    // 存下证据判定
                    grounded = ragRes.grounded();
                } else {
                    // 跑计算器/目录工具
                    ToolExecOutcome out = executeToolWithTimeoutAndRetry(
                            run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);
                    // 取出工具总结文字
                    toolOutputSummary = out.result().summaryText();
                    // 标记有据
                    grounded = true;
                }
            } else if (target == AgentRunState.RETRIEVING) {
                // 断点在检索处：直接跳过规划和验参，从 RETRIEVING 接着跑
                AgentTool ragTool = toolRegistry.getRequired("rag_search");
                // 准备检索参数
                Map<String, Object> ragArgs = "rag_search".equals(plan.primaryTool())
                        ? plan.toolArguments()
                        : Map.of("query", run.getQueryText(), "mode", mode.name(), "topK", topK);
                // 执行知识检索
                RagStepResult ragRes = executeRagStep(run, ragTool, toolContext, ragArgs, stepCounter, AgentEventListener.NO_OP);
                // 更新切片、引用和证据标志
                retrievedChunks = ragRes.chunks();
                // 更新引用列表
                citations = ragRes.citations();
                // 更新有据标志
                grounded = ragRes.grounded();
            } else if (target == AgentRunState.TOOL_EXECUTING) {
                // 断点在工具执行处：直接从 TOOL_EXECUTING 接着执行工具
                ToolExecOutcome out = executeToolWithTimeoutAndRetry(
                        run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);
                // 保存工具输出摘要
                toolOutputSummary = out.result().summaryText();
                // 标记有据
                grounded = true;
            }

            // 前置资料全部齐全后，最后统一走 SYNTHESIZING -> COMPLETED 收尾生成答案！
            return synthesizeAndComplete(
                    principal, conversation, run, run.getQueryText(), retrievedChunks, citations,
                    grounded, toolOutputSummary, stepCounter, start, false, AgentEventListener.NO_OP);
        } catch (ApiException ex) {
            // 恢复过程中遇到业务异常，补标 FAILED 后抛出
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                // 记录失败状态
                failRun(run, ex.getCode(), ex.getMessage(), start);
            }
            // 原样抛出
            throw ex;
        } catch (Exception ex) {
            // 恢复过程中遇到未知异常，补标 FAILED 并封装 500 抛出
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                // 记录失败状态
                failRun(run, "INTERNAL_ERROR", ex.getMessage(), start);
            }
            // 抛出恢复失败异常
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_ERROR", "Failed to resume agent run: " + ex.getMessage(), null, ex);
        }
    }

    /**
     * Human-in-the-loop ADMIN approval decision (strictly idempotent).
     */
    // 人工审批拍板（严格幂等）：只有管理员能点批准或驳回；点多次不会把同一条公告发两遍！
    public ApprovalDecisionResponse decideApproval(UserPrincipal principal, UUID approvalId, ApprovalDecisionRequest req) {
        // 第一关：严格检查调用者必须是 ADMIN 或 GLOBAL_ADMIN，普通员工直接 403 挡回
        accessControl.requireAdmin(principal);
        // 全球管理员可跨公司找审批单，普通公司管理员只能查本公司的审批单
        ApprovalRequest approval = principal.isGlobalAdmin()
                ? approvalRequestRepository.findById(approvalId)
                        .orElseThrow(() -> DomainExceptions.notFound("Approval request not found"))
                : approvalRequestRepository.findByIdAndWorkspaceId(approvalId, principal.workspaceId())
                        .orElseThrow(() -> DomainExceptions.notFound("Approval request not found"));
        // 查出这张审批单对应的智能体运行任务
        AgentRun run = agentRunRepository.findByIdAndWorkspaceId(approval.getAgentRunId(), approval.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Associated agent run not found"));

        // 幂等护盾：如果这张审批单之前早就批过或驳过了，直接原样返回旧结果，绝不再重复执行敏感动作！
        if (approval.getStatus() != ApprovalStatus.PENDING) {
            // 返回已做出的历史决定
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), run.getFinalAnswer());
        }

        // 核对任务当前确实正停在 AWAITING_APPROVAL 状态
        if (run.getState() != AgentRunState.AWAITING_APPROVAL) {
            // 状态对不上就报 409 冲突
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Agent run is not awaiting approval; current state is " + run.getState());
        }

        // 记下开始处理审批的时间戳
        long start = System.currentTimeMillis();
        // 接着之前的步骤序号往下记轨迹
        AtomicInteger stepCounter = new AtomicInteger(
                stepTraceRepository.countByWorkspaceIdAndAgentRunId(approval.getWorkspaceId(), run.getId()));

        // 记录是谁审批的、写了什么意见、几点几分审批的
        approval.setDecidedBy(principal.userId());
        // 记录审批备注
        approval.setDecisionComment(req.comment());
        // 记录审批时间
        approval.setDecidedAt(Instant.now());

        // 找到关联对话，方便最后往聊天里补发一条正式执行回执消息
        Conversation conversation = conversationRepository.findByIdAndWorkspaceId(run.getConversationId(), approval.getWorkspaceId())
                .orElse(null);

        // 分支 A：管理员点头同意了（approved = true） -> 验参执行敏感工具 -> 写回执 -> 任务完结！
        if (Boolean.TRUE.equals(req.approved())) {
            // 把审批单状态改为 APPROVED 并立刻落库
            approval.setStatus(ApprovalStatus.APPROVED);
            // 持久化审批单
            approval = approvalRequestRepository.save(approval);

            // 从工具箱取出待执行的敏感工具并还原当时封存的参数 JSON
            AgentTool tool = toolRegistry.getRequired(approval.getToolName());
            // 把参数 JSON 还原成 Map
            Map<String, Object> args = jsonUtils.fromJson(approval.getToolArgumentsJson(), new TypeReference<>() {});
            // 执行前再做一次参数体检保安全
            argumentValidator.validate(tool, args);

            // 组装工具执行上下文并带超时重试真正执行该敏感动作
            ToolContext toolContext = new ToolContext(principal, run.getConversationId(), run.getId(), RetrievalMode.HYBRID, 5, approval.getWorkspaceId());
            // 推进状态到 TOOL_EXECUTING 并执行敏感工具
            ToolExecOutcome execOutcome = executeToolWithTimeoutAndRetry(
                    run, tool, toolContext, args, AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);

            // 把工具返回的结构化回执存回审批单留档
            approval.setResultJson(jsonUtils.toJson(execOutcome.result().data()));
            // 保存审批单结果
            approval = approvalRequestRepository.save(approval);

            // 切到 SYNTHESIZING 整理给用户看的最终批准回执
            AgentRunState fromExec = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_approved_action", AgentEventListener.NO_OP, "汇总审批执行结果...");
            // 拼装工具回执，若管理员写了审批备注也一并附上
            String answer = execOutcome.result().summaryText()
                    + (req.comment() != null && !req.comment().isBlank() ? "\n\n> **审批备注**：" + req.comment() : "");
            // 记录合成步骤轨迹
            recordTrace(run, stepCounter.incrementAndGet(), fromExec, AgentRunState.SYNTHESIZING,
                    "synthesize_approved_action", tool.name(), Map.of("approved", true),
                    Map.of("answerLength", answer.length()), "SUCCEEDED", 0, System.currentTimeMillis() - start, null);

            // 切到终点站 COMPLETED 圆满收官
            AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "执行完成");
            // 更新任务最终答案、有据标志和累计耗时
            run.setFinalAnswer(answer);
            // 标记有据
            run.setGrounded(true);
            // 累加本次审批执行耗时
            run.setTotalLatencyMs(run.getTotalLatencyMs() + (System.currentTimeMillis() - start));
            // 保存任务记录
            agentRunRepository.save(run);
            // 记录任务完成轨迹
            recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                    "complete_run", null, null, Map.of("state", "COMPLETED"), "SUCCEEDED", 0, 1L, null);

            // 把这条成功发布的通知回执存进对话历史里
            persistAssistantMessage(approval.getWorkspaceId(), conversation, run.getId(), answer, true, List.of());
            // 返回审批单、任务详情和最终回执文本
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), answer);
        } else {
            // 分支 B：管理员驳回拒绝了（approved = false） -> 绝不调用敏感工具，直接生成驳回说明并关闭任务
            approval.setStatus(ApprovalStatus.REJECTED);
            // 把驳回原因记进审批单结果字段
            approval.setResultJson(jsonUtils.toJson(Map.of("status", "REJECTED", "reason", req.comment() == null ? "" : req.comment())));
            // 保存审批单
            approval = approvalRequestRepository.save(approval);

            // 直接从 AWAITING_APPROVAL 切到 SYNTHESIZING 写驳回通知
            AgentRunState fromWait = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_rejected_action", AgentEventListener.NO_OP, "生成审批驳回说明...");
            // 拼装清晰的驳回说明和驳回原因
            String answer = "管理员已拒绝执行敏感操作 `" + approval.getToolName() + "`（" + approval.getActionSummary() + "），该操作未生效。"
                    + (req.comment() != null && !req.comment().isBlank() ? "\n\n> **驳回原因**：" + req.comment() : "");
            // 记录生成驳回说明的步骤轨迹
            recordTrace(run, stepCounter.incrementAndGet(), fromWait, AgentRunState.SYNTHESIZING,
                    "synthesize_rejected_action", approval.getToolName(), Map.of("approved", false),
                    Map.of("status", "REJECTED"), "SUCCEEDED", 0, System.currentTimeMillis() - start, null);

            // 切到 COMPLETED 正式关闭该任务
            AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "已关闭");
            // 保存驳回答案和总耗时
            run.setFinalAnswer(answer);
            // 标记结论明确
            run.setGrounded(true);
            // 累加耗时
            run.setTotalLatencyMs(run.getTotalLatencyMs() + (System.currentTimeMillis() - start));
            // 保存任务实体
            agentRunRepository.save(run);
            // 记录任务完成轨迹
            recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                    "complete_run", null, null, Map.of("state", "COMPLETED", "approved", false), "SUCCEEDED", 0, 1L, null);

            // 把驳回结果写入聊天记录供发起员工知晓
            persistAssistantMessage(approval.getWorkspaceId(), conversation, run.getId(), answer, true, List.of());
            // 返回驳回后的完整响应
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), answer);
        }
    }

    // 列出历史智能体运行记录：全球管理员看全园区，本公司管理员看全公司，普通员工只看自己
    public List<AgentRunSummary> listRuns(UserPrincipal principal, int limit) {
        // 把单次查询条数限制在 1 到 100 之间防止拖慢数据库
        int safeLimit = Math.max(1, Math.min(100, limit));
        // 准备接收查出的运行记录列表
        List<AgentRun> runs;
        // 准备用户 ID -> 邮箱对照表，用来展示是谁发起的提问
        Map<UUID, String> emailById;
        // 按角色分级决定可见数据范围
        if (principal.isGlobalAdmin()) {
            // 全球管理员查看全园区最新运行记录
            runs = agentRunRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
            // 加载全园区用户邮箱映射
            emailById = userRepository.findAllByOrderByCreatedAtAsc()
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        } else {
            // 本公司管理员看全公司记录，普通员工只看本人记录
            runs = principal.isAdmin()
                    ? agentRunRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId(), PageRequest.of(0, safeLimit))
                    : agentRunRepository.findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(principal.workspaceId(), principal.userId(), PageRequest.of(0, safeLimit));
            // 加载本公司用户邮箱映射
            emailById = userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId())
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        }

        // 把实体列表转成前端历史日志页需要的摘要 DTO 列表
        return runs.stream()
                .map(r -> new AgentRunSummary(
                        r.getId(), r.getConversationId(), r.getUserId(),
                        emailById.getOrDefault(r.getUserId(), ""),
                        r.getQueryText(), r.getState(), r.getCurrentStep(),
                        r.isGrounded(), r.getTotalLatencyMs(), r.getCreatedAt(), r.getUpdatedAt()
                ))
                .toList();
    }

    // 查看某条任务的完整步骤轨迹和检查点详情（严格防越权偷看同事任务）
    public AgentRunDetail getRunDetail(UserPrincipal principal, UUID runId) {
        // 先按租户范围找任务
        AgentRun run = findAccessibleRun(principal, runId);
        // 普通员工企图偷看别人的运行记录立刻 403 拦截
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            // 抛出禁止访问异常
            throw DomainExceptions.forbidden("Access denied to another user's agent run");
        }
        // 转成完整详情 DTO 返回
        return toRunDetail(run);
    }

    // 列出人工审批单列表：同样严格按“全球管理员 / 公司管理员 / 发起人本人”三级隔离
    public List<ApprovalRequestDto> listApprovals(UserPrincipal principal, ApprovalStatus status) {
        // 准备接收查出的审批单列表
        List<ApprovalRequest> list;
        // 分角色按需带上状态筛选查库
        if (principal.isGlobalAdmin()) {
            // 全球管理员看全园区审批单
            list = status != null
                    ? approvalRequestRepository.findByStatusOrderByCreatedAtDesc(status)
                    : approvalRequestRepository.findAllByOrderByCreatedAtDesc();
        } else if (principal.isAdmin()) {
            // 公司管理员看本公司全部审批单
            list = status != null
                    ? approvalRequestRepository.findByWorkspaceIdAndStatusOrderByCreatedAtDesc(principal.workspaceId(), status)
                    : approvalRequestRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId());
        } else {
            // 普通员工只能看自己提交的审批单
            list = status != null
                    ? approvalRequestRepository.findByWorkspaceIdAndRequestedByAndStatusOrderByCreatedAtDesc(
                            principal.workspaceId(), principal.userId(), status)
                    : approvalRequestRepository.findByWorkspaceIdAndRequestedByOrderByCreatedAtDesc(
                            principal.workspaceId(), principal.userId());
        }
        // 转换成带申请人与审批人姓名的 DTO 列表返回
        return list.stream().map(this::toApprovalDto).toList();
    }

    // 按多租户规则查找指定任务：全球管理员全库查，其余用户严锁本公司 ID
    private AgentRun findAccessibleRun(UserPrincipal principal, UUID runId) {
        // 全球管理员直接按主键查
        if (principal.isGlobalAdmin()) {
            // 找不到报 404
            return agentRunRepository.findById(runId)
                    .orElseThrow(() -> DomainExceptions.notFound("Agent run not found"));
        }
        // 普通租户必须同时匹配任务 ID 和本公司 workspaceId
        return agentRunRepository.findByIdAndWorkspaceId(runId, principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Agent run not found"));
    }

    // 供自动化测试直接验证“参数校验 + 超时 + 失败重试”机制的直通执行入口
    public ToolExecutionResult executeToolWithTimeoutAndRetryDirect(AgentTool tool,
                                                                    ToolContext context,
                                                                    Map<String, Object> arguments,
                                                                    int timeoutSeconds,
                                                                    int maxRetries) {
        // 先跑一遍参数 Schema 校验
        argumentValidator.validate(tool, arguments);
        // 用指定超时秒数和重试次数运行工具并取出结果
        return invokeToolWithTimeoutAndRetry(tool, context, arguments, timeoutSeconds, maxRetries).result();
    }

    // 敏感操作停靠站：切到 AWAITING_APPROVAL，生成持久化审批单，推送提醒卡片并温柔暂停等待管理员审核
    private ChatAskResponse enterApprovalGate(UserPrincipal principal,
                                              Conversation conversation,
                                              AgentRun run,
                                              AgentTool tool,
                                              AgentPlan plan,
                                              AtomicInteger stepCounter,
                                              long runStart,
                                              AgentEventListener cb) {
        // 记下进入审批门的时间
        long start = System.currentTimeMillis();
        // 状态机切入 AWAITING_APPROVAL 并通知前端
        AgentRunState from = transitionAndSave(run, AgentRunState.AWAITING_APPROVAL, "awaiting_admin_approval", cb,
                "敏感操作需要管理员人工审批...");

        // 从工具参数里提取标题和受众，拼成给管理员一目了然的操作摘要
        String title = String.valueOf(plan.toolArguments().getOrDefault("title", "企业制度通知"));
        // 提取目标受众
        String audience = String.valueOf(plan.toolArguments().getOrDefault("audience", "ALL_EMPLOYEES"));

        // 幂等创建审批单：若该任务之前已经建过审批单就复用，否则新建一条 PENDING 审批单落库
        ApprovalRequest approval = approvalRequestRepository
                .findByWorkspaceIdAndAgentRunId(principal.workspaceId(), run.getId())
                .orElseGet(() -> {
                    // 构造新审批申请实体
                    ApprovalRequest created = new ApprovalRequest();
                    // 绑定租户 ID
                    created.setWorkspaceId(principal.workspaceId());
                    // 关联智能体运行任务 ID
                    created.setAgentRunId(run.getId());
                    // 记录发起员工 ID
                    created.setRequestedBy(principal.userId());
                    // 记录待审批的敏感工具名
                    created.setToolName(tool.name());
                    // 写清楚具体要向谁发布什么公告
                    created.setActionSummary("向 " + audience + " 发布《" + title + "》");
                    // 把完整参数 JSON 封存起来，批准后按原样执行
                    created.setToolArgumentsJson(jsonUtils.toJson(plan.toolArguments()));
                    // 初始状态设为待审批 PENDING
                    created.setStatus(ApprovalStatus.PENDING);
                    // 落库保存审批单
                    return approvalRequestRepository.save(created);
                });

        // 拼一段礼貌清楚的待审批提示消息展示在聊天框里
        String pendingAnswer = "该操作属于敏感对外发布动作（`" + tool.name() + "`），已暂停并提交管理员人工审批。\n\n"
                + "- **审批单号**：`" + approval.getId() + "`\n"
                + "- **操作摘要**：" + approval.getActionSummary() + "\n"
                + "- **当前状态**：`AWAITING_APPROVAL`（待管理员批准后自动执行）";

        // 更新任务的阶段性回复与耗时
        run.setFinalAnswer(pendingAnswer);
        // 标记为明确系统响应
        run.setGrounded(true);
        // 记录从起跑到暂停的总耗时
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        // 保存任务状态
        agentRunRepository.save(run);

        // 记一笔“提交人工审批”的步骤轨迹
        long approvalLatency = System.currentTimeMillis() - start;
        // 写入人工审批等待轨迹
        recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.AWAITING_APPROVAL,
                "request_human_approval", tool.name(), plan.toolArguments(),
                Map.of("approvalId", approval.getId().toString(), "status", "PENDING"),
                "WAITING_APPROVAL", 0, approvalLatency, null);
        // 推送细粒度“已暂停并等待管理员审批”步骤事件
        cb.onStep(run.getId(), run.getConversationId(), "await_human_approval", AgentRunState.AWAITING_APPROVAL,
                "已暂停并等待管理员审批", "敏感操作 " + tool.name() + " 已生成审批单，等待管理员授权",
                "done", tool.name(), approvalLatency);

        // 把待审批提示消息写进对话历史，并通过回调向流式前端推送审批卡片
        Message msg = persistAssistantMessage(principal.workspaceId(), conversation, run.getId(), pendingAnswer, true, List.of());
        // 转成前端需要的审批单 DTO
        ApprovalRequestDto approvalDto = toApprovalDto(approval);
        // 通知流式监听器弹出审批卡片
        cb.onApprovalRequired(run.getId(), approvalDto);

        // 组装响应返回给调用方
        return buildChatAskResponse(run, msg.getId(), List.of(), approvalDto);
    }

    // 遇到协作中断请求时的体面收尾：切状态到 INTERRUPTED、存下检查点 JSON 并记入轨迹
    private ChatAskResponse handleInterruption(AgentRun run,
                                               AtomicInteger stepCounter,
                                               AgentCheckpoint checkpoint,
                                               long runStart,
                                               AgentEventListener cb) {
        // 状态机切到 INTERRUPTED 并通知前端
        AgentRunState from = transitionAndSave(run, AgentRunState.INTERRUPTED, "interrupted_checkpoint_saved", cb,
                "任务已协作中断并保存检查点");
        // 把当前阶段全部成果序列化存进检查点字段
        run.setCheckpointJson(jsonUtils.toJson(checkpoint));
        // 记录中断前累计耗时
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        // 保存任务记录
        agentRunRepository.save(run);

        // 记一笔检查点中断轨迹
        recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.INTERRUPTED,
                "checkpoint_interrupt", null, null,
                Map.of("resumeTargetState", checkpoint.resumeTargetState().name()),
                "INTERRUPTED", 0, 1L, null);

        // 返回当前中断态响应包裹
        return buildChatAskResponse(run, null, checkpoint.citations(), null);
    }

    // 内部小记录：打包单次知识库检索步骤带回的切片、引用和证据判定标志
    private record RagStepResult(List<RetrievedChunkDto> chunks, List<CitationDto> citations, boolean grounded) {}

    // 专门运行 rag_search 工具的步骤封装：切到 RETRIEVING 状态、推送检索前后 step 事件并拆出切片、引用和 grounded 标记
    private RagStepResult executeRagStep(AgentRun run,
                                         AgentTool ragTool,
                                         ToolContext toolContext,
                                         Map<String, Object> args,
                                         AtomicInteger stepCounter,
                                         AgentEventListener cb) {
        // 推送细粒度“混合检索企业知识库”开始事件
        cb.onStep(run.getId(), run.getConversationId(), "execute_rag_search", AgentRunState.RETRIEVING,
                "混合检索企业知识库", "正在通过 PostgreSQL pgvector 语义向量 + BM25 关键词 RRF 融合检索...",
                "running", "rag_search", null);
        // 带超时和重试执行 rag_search 工具（失败时也推送 failed 事件）
        ToolExecOutcome outcome;
        // 捕获检索异常并推送失败步骤事件
        try {
            // 执行带超时重试的知识库检索
            outcome = executeToolWithTimeoutAndRetry(
                    run, ragTool, toolContext, args, AgentRunState.RETRIEVING, stepCounter, cb);
        } catch (Exception ex) {
            // 通知前端知识库检索失败
            cb.onStep(run.getId(), run.getConversationId(), "execute_rag_search", AgentRunState.RETRIEVING,
                    "知识库检索失败", ex.getMessage(), "failed", "rag_search", null);
            // 异常交回外层处理
            throw ex;
        }
        // 从工具输出字典拆出完整切片列表
        List<RetrievedChunkDto> chunks = extractRetrievedChunks(outcome.result().data());
        // 拆出 [1][2] 引用卡片列表
        List<CitationDto> citations = extractCitations(outcome.result().data());
        // 拆出防幻觉证据判定结果
        boolean grounded = Boolean.TRUE.equals(outcome.result().data().get("grounded"));
        // 拆出最高匹配分值用于展示给用户
        double topScore = extractDouble(outcome.result().data().get("topScore"));
        // 推送细粒度“知识库检索完成”事件（带命中条数、最高分和来源文档名）
        cb.onStep(run.getId(), run.getConversationId(), "execute_rag_search", AgentRunState.RETRIEVING,
                "知识库检索完成", formatRagStepDetail(chunks, topScore, grounded),
                "done", "rag_search", outcome.latencyMs());
        // 打包交回上层流程
        return new RagStepResult(chunks, citations, grounded);
    }

    // 终章大合成快捷重载（供断点恢复流程复用，内部自动加载最近对话历史）
    private ChatAskResponse synthesizeAndComplete(UserPrincipal principal,
                                                  Conversation conversation,
                                                  AgentRun run,
                                                  String userMessage,
                                                  List<RetrievedChunkDto> retrievedChunks,
                                                  List<CitationDto> citations,
                                                  boolean grounded,
                                                  String toolOutputSummary,
                                                  AtomicInteger stepCounter,
                                                  long runStart,
                                                  boolean streaming,
                                                  AgentEventListener cb) {
        // 加载最近历史消息后委托给主合成方法
        List<AiMessage> history = loadRecentHistory(principal.workspaceId(), conversation.getId(), userMessage);
        // 调用携带预加载历史的完整合成流程
        return synthesizeAndComplete(
                principal, conversation, run, userMessage, retrievedChunks, citations, grounded,
                toolOutputSummary, history, stepCounter, runStart, streaming, cb);
    }

    // 终章大合成（SYNTHESIZING -> COMPLETED）：没证据直接诚实拒答防幻觉，有证据就喂给大模型写带引用的好答案
    private ChatAskResponse synthesizeAndComplete(UserPrincipal principal,
                                                  Conversation conversation,
                                                  AgentRun run,
                                                  String userMessage,
                                                  List<RetrievedChunkDto> retrievedChunks,
                                                  List<CitationDto> citations,
                                                  boolean grounded,
                                                  String toolOutputSummary,
                                                  List<AiMessage> preloadedHistory,
                                                  AtomicInteger stepCounter,
                                                  long runStart,
                                                  boolean streaming,
                                                  AgentEventListener cb) {
        // 记下开始合成回答的时间
        long synthStart = System.currentTimeMillis();
        // 状态机切入 SYNTHESIZING 并通知前端
        AgentRunState fromBeforeSynth = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_answer", cb,
                "正在基于已授权知识库证据生成带引用回答...");
        // 推送细粒度“大模型思考并生成回答”开始事件
        cb.onStep(run.getId(), run.getConversationId(), "synthesize_answer", AgentRunState.SYNTHESIZING,
                "大模型思考并生成回答",
                "调用 " + aiModelClient.chatModelName()
                        + (citations.isEmpty()
                        ? "（无充分证据，执行防幻觉拒答校验）"
                        : " 基于 " + citations.size() + " 条授权原文组织带引用答复..."),
                "running", null, null);

        // 直接复用预加载的最近几轮聊天记录让大模型懂上下文，然后组装严谨的防幻觉提示词
        List<AiMessage> history = preloadedHistory != null ? preloadedHistory : List.of();
        // 只有 grounded=true 时才把检索切片塞进提示词，避免弱相关碎片干扰模型
        List<AiMessage> promptMessages = promptBuilder.buildGroundedMessages(
                userMessage, grounded ? retrievedChunks : List.of(), toolOutputSummary, history);

        // 准备接收模型产出的回答对象
        AiChatResponse aiResponse;
        // 判断当前到底有没有扎实证据（知识库检索达标，或者有确定性工具结果）
        boolean hasEvidence = grounded || (toolOutputSummary != null && !toolOutputSummary.isBlank());
        // 包裹模型调用，确保上游报错时也能推送 failed 步骤事件
        try {
            // 零证据时严防幻觉：干脆不调外网大模型瞎发挥，直接吐出标准诚实拒答语！
            if (!hasEvidence) {
                // 取用统一的标准拒答话术
                String refusal = LocalTestAiClient.REFUSAL_MESSAGE;
                // 流式模式下照样按每 10 字一段推给前端保持丝滑体验
                if (streaming) {
                    // 分段推送拒答文字
                    for (int i = 0; i < refusal.length(); i += 10) {
                        // 推送当前文字段
                        cb.onToken(run.getId(), refusal.substring(i, Math.min(refusal.length(), i + 10)));
                    }
                }
                // 构造零 Token 消耗的拒答响应
                aiResponse = new AiChatResponse(refusal, aiModelClient.providerName(), aiModelClient.chatModelName(),
                        TokenUsage.zero(), 1L);
            } else {
                // 有真凭实据时，正式请 AI 大模型出马（流式或非流式）生成回答，流式同时监听正文和深度思考流
                AiChatRequest aiReq = new AiChatRequest(promptMessages, true, userMessage);
                // 根据是否开启流式分别调用带思考回调的 streamChat 或普通 chat
                aiResponse = streaming
                        ? aiModelClient.streamChat(
                                aiReq,
                                delta -> cb.onToken(run.getId(), delta),
                                reasoningDelta -> cb.onReasoning(run.getId(), reasoningDelta))
                        : aiModelClient.chat(aiReq);
                // 把这次大模型调用的 Token 消耗和预估花费记进账单日志表
                aiUsageService.recordUsage(
                        principal.workspaceId(), principal.userId(), run.getId(),
                        streaming ? "CHAT_STREAM" : "CHAT_ASK",
                        aiResponse.provider(), aiResponse.model(),
                        aiResponse.usage(), aiResponse.latencyMs(), true, null);
            }
        } catch (Exception ex) {
            // 模型调用失败时推送 failed 步骤事件，防止前端时间线一直转圈
            cb.onStep(run.getId(), run.getConversationId(), "synthesize_answer", AgentRunState.SYNTHESIZING,
                    "回答生成失败", ex.getMessage(), "failed", null, System.currentTimeMillis() - synthStart);
            // 异常交给外层统一记录 FAILED 状态
            throw ex;
        }

        // 取出最终生成的回答正文
        String finalAnswer = aiResponse.content();
        // 二次核验：即使检索命中了，如果大模型自己诚实整句拒答了，也老实标成 grounded=false 并清空引用
        boolean finalGrounded = hasEvidence && !isFullRefusalAnswer(finalAnswer);
        // 只有最终判定有据可查时才保留引用卡片
        List<CitationDto> finalCitations = finalGrounded ? citations : List.of();
        // 计算合成阶段耗时毫秒数
        long synthLatency = System.currentTimeMillis() - synthStart;

        // 记一笔“回答合成”步骤轨迹（带供应商、模型和总 Token 数）
        recordTrace(run, stepCounter.incrementAndGet(), fromBeforeSynth, AgentRunState.SYNTHESIZING,
                "synthesize_answer", null,
                Map.of("groundedEvidence", hasEvidence, "citationCount", finalCitations.size(), "streaming", streaming),
                Map.of("provider", aiResponse.provider(), "model", aiResponse.model(),
                        "totalTokens", aiResponse.usage().totalTokens()),
                "SUCCEEDED", 0, synthLatency, null);
        // 推送细粒度“回答生成完成”事件（带模型名、Token 消耗与溯源结论）
        cb.onStep(run.getId(), run.getConversationId(), "synthesize_answer", AgentRunState.SYNTHESIZING,
                "回答生成完成",
                "模型 " + aiResponse.model() + " · 消耗 " + aiResponse.usage().totalTokens()
                        + " tokens · " + (finalGrounded ? "已溯源" : "无依据已拒答"),
                "done", null, synthLatency);

        // 正式切到终点站 COMPLETED！
        AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", cb, "回答生成完成");
        // 把最终答案、有据标志、引用 JSON、累计 Token、累计费用和总耗时全部更新到任务记录
        run.setFinalAnswer(finalAnswer);
        // 保存最终有据标志
        run.setGrounded(finalGrounded);
        // 序列化保存最终引用列表
        run.setCitationsJson(jsonUtils.toJson(finalCitations));
        // 累加输入 Token 数
        run.setPromptTokens(run.getPromptTokens() + aiResponse.usage().promptTokens());
        // 累加输出 Token 数
        run.setCompletionTokens(run.getCompletionTokens() + aiResponse.usage().completionTokens());
        // 累加估算花费美元
        run.setEstimatedCostUsd(run.getEstimatedCostUsd().add(aiResponse.usage().estimatedCostUsd()));
        // 记下端到端总耗时
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        // 落库保存完结状态
        agentRunRepository.save(run);

        // 记下最后一步 COMPLETED 轨迹
        recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                "complete_run", null, null,
                Map.of("grounded", finalGrounded, "latencyMs", run.getTotalLatencyMs()),
                "SUCCEEDED", 0, 1L, null);

        // 把这条 AI 回答正式存进聊天记录 messages 表
        Message assistantMsg = persistAssistantMessage(
                principal.workspaceId(), conversation, run.getId(), finalAnswer, finalGrounded, finalCitations);

        // 打包完整问答大礼包交回上层
        return buildChatAskResponse(run, assistantMsg.getId(), finalCitations, null);
    }

    // 内部小记录：工具执行成果 + 重试次数 + 总耗时
    private record ToolExecOutcome(ToolExecutionResult result, int retryCount, long latencyMs) {}

    // 推进状态机并带超时重试执行一把工具，不管成功还是失败都把详细记录写入步骤轨迹表
    private ToolExecOutcome executeToolWithTimeoutAndRetry(AgentRun run,
                                                           AgentTool tool,
                                                           ToolContext context,
                                                           Map<String, Object> arguments,
                                                           AgentRunState targetState,
                                                           AtomicInteger stepCounter,
                                                           AgentEventListener cb) {
        // 区分知识检索和其他工具，给出友好的前端进度播报文案
        String stepMsg = targetState == AgentRunState.RETRIEVING
                ? "正在执行混合知识库检索 (Hybrid RAG)..."
                : "正在执行工具: " + tool.name() + "...";
        // 切换状态机到目标执行态
        AgentRunState from = transitionAndSave(run, targetState, "execute_" + tool.name(), cb, stepMsg);
        // 记下计时起点
        long start = System.currentTimeMillis();
        // 带超时重试调用工具并留痕
        try {
            // 运行工具
            ToolExecOutcome outcome = runToolWithTimeoutAndRetry(tool, context, arguments);
            // 成功后写入带重试次数和耗时的轨迹
            recordTrace(run, stepCounter.incrementAndGet(), from, targetState,
                    "execute_" + tool.name(), tool.name(), arguments,
                    Map.of("success", outcome.result().success(), "summary", outcome.result().summaryText()),
                    "SUCCEEDED", outcome.retryCount(), outcome.latencyMs(), null);
            // 返回执行成果
            return outcome;
        } catch (Exception ex) {
            // 彻底失败时也记下失败轨迹与报错信息，然后把异常抛给上层处理
            long elapsed = System.currentTimeMillis() - start;
            // 写入失败轨迹
            recordTrace(run, stepCounter.incrementAndGet(), from, targetState,
                    "execute_" + tool.name(), tool.name(), arguments, null,
                    "FAILED", appProperties.getAgent().getToolMaxRetries(), elapsed, ex.getMessage());
            // 继续向上抛出异常
            throw ex;
        }
    }

    // 使用配置里的默认超时秒数和最大重试次数来执行工具
    private ToolExecOutcome runToolWithTimeoutAndRetry(AgentTool tool, ToolContext context, Map<String, Object> arguments) {
        // 转发给带显式超时和重试次数的底层执行方法
        return invokeToolWithTimeoutAndRetry(
                tool, context, arguments,
                appProperties.getAgent().getToolTimeoutSeconds(),
                appProperties.getAgent().getToolMaxRetries()
        );
    }

    // 工具执行安全沙箱：把工具放到独立线程里限时跑，卡死超时或遇到临时故障就按退避策略有限重试
    private ToolExecOutcome invokeToolWithTimeoutAndRetry(AgentTool tool,
                                                          ToolContext context,
                                                          Map<String, Object> arguments,
                                                          int timeoutSeconds,
                                                          int maxRetries) {
        // 记下总计时起点
        long start = System.currentTimeMillis();
        // 算好总尝试次数（首试 1 次 + 最大重试次数）
        int maxAttempts = Math.max(1, maxRetries + 1);
        // 记下最近一次失败的异常
        Exception lastError = null;
        // 统计实际发生了几次重试
        int retries = 0;

        // 按次数上限循环尝试运行工具
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            // 把工具执行丢进守护线程池，方便用 Future 掐表控超时
            Future<ToolExecutionResult> future = toolExecutor.submit(() -> tool.execute(context, arguments));
            // 限时等待工具返回结果
            try {
                // 最多等 timeoutSeconds 秒（至少 1 秒），拿到结果就立刻胜利返回
                ToolExecutionResult result = future.get(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
                // 返回工具成果、重试次数和总耗时
                return new ToolExecOutcome(result, retries, System.currentTimeMillis() - start);
            } catch (TimeoutException te) {
                // 超时立刻取消后台卡住的线程，防止空转浪费资源
                future.cancel(true);
                // 记录超时异常
                lastError = te;
                // 还有重试额度就歇一会儿再试，用完则抛 504 TOOL_TIMEOUT
                if (attempt < maxAttempts) {
                    // 重试次数加 1
                    retries++;
                    // 打一条超时重试警告
                    log.warn("Tool '{}' timed out after {}s (attempt {}/{}); retrying", tool.name(), timeoutSeconds, attempt, maxAttempts);
                    // 递增短暂退避等待
                    sleepQuietly(50L * attempt);
                } else {
                    // 彻底超时返回 504 网关超时错误
                    throw new ApiException(org.springframework.http.HttpStatus.GATEWAY_TIMEOUT,
                            "TOOL_TIMEOUT", "Tool '" + tool.name() + "' timed out after " + timeoutSeconds + "s", null, te);
                }
            } catch (ExecutionException ee) {
                // 解包工具内部真正抛出的原始异常
                Throwable cause = ee.getCause();
                // 如果是 4xx 客户端错误（如权限不够、参数不对），重跑也没用，直接立刻抛出！
                if (cause instanceof ApiException apiEx && apiEx.getStatus().is4xxClientError()) {
                    // 不重试，立刻抛出 4xx 异常
                    throw apiEx;
                }
                // 记下可重试的服务端/瞬时异常
                lastError = (cause instanceof Exception e) ? e : new RuntimeException(cause);
                // 还有重试机会就稍等重试，否则抛出最终失败异常
                if (attempt < maxAttempts) {
                    // 重试次数加 1
                    retries++;
                    // 记录失败重试警告
                    log.warn("Tool '{}' failed on attempt {}/{}: {}; retrying", tool.name(), attempt, maxAttempts, lastError.getMessage());
                    // 递增短暂退避等待
                    sleepQuietly(50L * attempt);
                } else {
                    // 如果原始异常本来就是 ApiException 直接透传
                    if (cause instanceof ApiException apiEx) {
                        // 透传业务异常
                        throw apiEx;
                    }
                    // 其他异常包装成 502 TOOL_EXECUTION_FAILED 抛出
                    throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                            "TOOL_EXECUTION_FAILED", "Tool '" + tool.name() + "' failed after retries: " + lastError.getMessage(), null, lastError);
                }
            } catch (InterruptedException ie) {
                // 当前等待线程被外部打断时取消任务并恢复中断标志
                future.cancel(true);
                // 恢复线程中断状态
                Thread.currentThread().interrupt();
                // 抛出 503 工具中断异常
                throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "TOOL_INTERRUPTED", "Tool execution interrupted", null, ie);
            }
        }
        // 兜底：所有循环跑完仍未返回时抛失败异常
        throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                "TOOL_EXECUTION_FAILED", "Tool execution failed", null, lastError);
    }

    // 快捷连招：状态机检票切站 -> 落库保存 -> 立刻向流式前端播报最新进度
    private AgentRunState transitionAndSave(AgentRun run, AgentRunState target, String stepName,
                                            AgentEventListener cb, String statusMessage) {
        // 通过状态机验证并切换状态
        AgentRunState from = stateMachine.transition(run, target, stepName);
        // 立刻把最新状态落库
        agentRunRepository.save(run);
        // 通过事件监听器把新状态推送给前端
        cb.onStatus(run.getId(), run.getConversationId(), target, stepName, statusMessage);
        // 返回切换前的旧状态供记轨迹使用
        return from;
    }

    // 把运行失败的任务稳妥落到 FAILED 终点站，并补记一条失败轨迹方便排错
    private void failRun(AgentRun run, String errorCode, String errorMessage, long runStart) {
        // 确认当前状态允许转入 FAILED
        if (stateMachine.isTransitionAllowed(run.getState(), AgentRunState.FAILED)) {
            // 切状态机到 FAILED
            AgentRunState from = stateMachine.transition(run, AgentRunState.FAILED, "failed");
            // 保存结构化错误码
            run.setErrorCode(errorCode);
            // 保存可读报错信息
            run.setErrorMessage(errorMessage);
            // 保存失败前的累计耗时
            run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
            // 落库保存任务状态
            agentRunRepository.save(run);
            // 算出下一条轨迹序号
            int order = stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), run.getId()) + 1;
            // 记一笔失败终点轨迹
            recordTrace(run, order, from, AgentRunState.FAILED, "run_failed", null, null,
                    Map.of("errorCode", errorCode == null ? "ERROR" : errorCode), "FAILED", 0, 0L, errorMessage);
        }
    }

    // 双重检查是否有人按了“中断”：先看极快的内存红旗，再顺手瞄一眼数据库标志防跨实例漏看
    private boolean checkInterrupt(AgentRun run, AtomicBoolean localFlag) {
        // 内存红旗已拉起就直接返回 true
        if (localFlag.get()) {
            // 检测到中断请求
            return true;
        }
        // 兜底查数据库里的 interruptRequested 字段
        return agentRunRepository.findByIdAndWorkspaceId(run.getId(), run.getWorkspaceId())
                .map(AgentRun::isInterruptRequested)
                .orElse(false);
    }

    // 决定不同状态下被中断后，将来点击恢复应该从哪一站重新出发
    private AgentRunState resolveResumeTarget(AgentRunState currentState) {
        // 等审批被中断必须退回 PLANNING 重检审批门；检索期中断退回 RETRIEVING；工具期中断退回 TOOL_EXECUTING
        return switch (currentState) {
            case CREATED, PLANNING, AWAITING_APPROVAL -> AgentRunState.PLANNING;
            case TOOL_VALIDATION, RETRIEVING -> AgentRunState.RETRIEVING;
            case TOOL_EXECUTING -> AgentRunState.TOOL_EXECUTING;
            default -> AgentRunState.SYNTHESIZING;
        };
    }

    // 读取同一场对话里最近的若干条历史消息（自动剔除刚发出来的当前提问，避免在提示词里重复出现两遍）
    private List<AiMessage> loadRecentHistory(UUID workspaceId, UUID conversationId, String currentMessage) {
        // 按时间顺序查出这场对话的全部消息
        List<Message> all = messageRepository.findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(workspaceId, conversationId);
        // 读取配置里允许携带的最大历史消息条数
        int maxHistory = Math.max(0, appProperties.getAgent().getMaxHistoryMessages());
        // 没历史或配置不带历史就直接返回空表
        if (all.isEmpty() || maxHistory == 0) {
            // 返回空历史列表
            return List.of();
        }
        // 如果最后一条恰好就是正在回答的这条用户提问，把游标往前挪一格排除掉
        int end = all.size();
        // 检查最后一条是否等于当前提问
        if (end > 0 && all.get(end - 1).getRole() == MessageRole.USER
                && Objects.equals(all.get(end - 1).getContent(), currentMessage)) {
            // 排除当前最新一条提问
            end--;
        }
        // 只保留末尾最近的 maxHistory 条历史对话，防上下文太长超支
        int start = Math.max(0, end - maxHistory);
        // 转换成 AI 模型要求的 user/assistant 消息列表
        List<AiMessage> history = new ArrayList<>();
        // 逐条封装历史消息
        for (int i = start; i < end; i++) {
            // 取出第 i 条历史消息
            Message m = all.get(i);
            // 映射角色并加入列表
            history.add(new AiMessage(m.getRole() == MessageRole.USER ? "user" : "assistant", m.getContent()));
        }
        // 返回裁剪好的历史对话
        return history;
    }

    // 把 AI 助手生成的回答作为 ASSISTANT 消息存进 messages 表，并刷新对话活跃时间
    private Message persistAssistantMessage(UUID workspaceId, Conversation conversation, UUID runId,
                                            String content, boolean grounded, List<CitationDto> citations) {
        // 构造助手回复消息实体
        Message msg = new Message();
        // 绑定租户 ID
        msg.setWorkspaceId(workspaceId);
        // 绑定对话 ID
        msg.setConversationId(conversation != null ? conversation.getId() : null);
        // 标记发言人为 AI 助手
        msg.setRole(MessageRole.ASSISTANT);
        // 写入回答正文
        msg.setContent(content);
        // 写入有据可查标志
        msg.setGrounded(grounded);
        // 序列化保存引用卡片清单
        msg.setCitationsJson(jsonUtils.toJson(citations));
        // 关联本次智能体任务 ID 方便点击查看轨迹
        msg.setAgentRunId(runId);
        // 估算并记下回答的 Token 数
        msg.setTokenCount(aiUsageService.estimateTokens(content));
        // 如果关联对话存在，落库保存消息并刷新对话最新活跃时间
        if (conversation != null) {
            // 保存消息实体
            msg = messageRepository.save(msg);
            // 刷新对话更新时间
            conversation.setUpdatedAt(Instant.now());
            // 保存对话主表
            conversationRepository.save(conversation);
        }
        // 返回保存后的消息对象
        return msg;
    }

    // 把智能体走过的每一步（起止状态、工具、输入、输出、状态、重试数、耗时、报错）全部写进轨迹表留痕
    private void recordTrace(AgentRun run, int order, AgentRunState from, AgentRunState to,
                             String stepName, String toolName, Object input, Object output,
                             String status, int retryCount, long latencyMs, String errorMessage) {
        // 新建一条步骤轨迹记录实体
        AgentStepTrace trace = new AgentStepTrace();
        // 绑定租户 ID
        trace.setWorkspaceId(run.getWorkspaceId());
        // 绑定所属智能体运行任务 ID
        trace.setAgentRunId(run.getId());
        // 记录步骤序号
        trace.setStepOrder(order);
        // 记录跳出前的旧状态
        trace.setFromState(from);
        // 记录进入后的新状态
        trace.setToState(to);
        // 记录步骤名称
        trace.setStepName(stepName);
        // 记录用到的工具名
        trace.setToolName(toolName);
        // 输入参数非空时转 JSON 保存
        trace.setInputJson(input != null ? jsonUtils.toJson(input) : null);
        // 输出结果非空时转 JSON 保存
        trace.setOutputJson(output != null ? jsonUtils.toJson(output) : null);
        // 记录步骤执行状态
        trace.setStatus(status);
        // 记录重试次数
        trace.setRetryCount(retryCount);
        // 记录耗时毫秒数
        trace.setLatencyMs(latencyMs);
        // 记录可能的报错信息
        trace.setErrorMessage(errorMessage);
        // 落库保存轨迹
        stepTraceRepository.save(trace);
    }

    // 把本次智能体运行记录、全部轨迹、账单、引用和待审卡片汇总打包成 ChatAskResponse
    private ChatAskResponse buildChatAskResponse(AgentRun run, UUID messageId,
                                                 List<CitationDto> citations, ApprovalRequestDto pendingApproval) {
        // 加载本次运行的完整步骤轨迹列表
        List<StepTraceDto> traces = loadTraces(run.getWorkspaceId(), run.getId());
        // 汇总本次运行的 Token 与预估美元账单
        UsageSummaryDto usage = new UsageSummaryDto(
                run.getPromptTokens(), run.getCompletionTokens(),
                run.getPromptTokens() + run.getCompletionTokens(),
                run.getEstimatedCostUsd() != null ? run.getEstimatedCostUsd() : BigDecimal.ZERO
        );
        // 组装完整问答响应大礼包返回
        return new ChatAskResponse(
                run.getConversationId(), messageId, run.getId(), run.getState(),
                run.getFinalAnswer(), run.isGrounded(), citations, pendingApproval, traces, usage, run.getTotalLatencyMs()
        );
    }

    // 把数据库里的 AgentRun 实体补全轨迹、关联审批单和账单，转成详细排错 DTO
    private AgentRunDetail toRunDetail(AgentRun run) {
        // 加载全部步骤轨迹
        List<StepTraceDto> traces = loadTraces(run.getWorkspaceId(), run.getId());
        // 查找可能关联的人工审批单
        ApprovalRequestDto approval = approvalRequestRepository
                .findByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), run.getId())
                .map(this::toApprovalDto)
                .orElse(null);
        // 汇总 Token 与费用账单
        UsageSummaryDto usage = new UsageSummaryDto(
                run.getPromptTokens(), run.getCompletionTokens(),
                run.getPromptTokens() + run.getCompletionTokens(),
                run.getEstimatedCostUsd() != null ? run.getEstimatedCostUsd() : BigDecimal.ZERO
        );
        // 返回完整的任务详情 DTO
        return new AgentRunDetail(
                run.getId(), run.getConversationId(), run.getUserId(), run.getQueryText(),
                run.getState(), run.getCurrentStep(), run.isInterruptRequested(), run.getCheckpointJson(),
                run.getFinalAnswer(), run.isGrounded(), run.getErrorMessage(), run.getTotalLatencyMs(),
                traces, approval, usage, run.getCreatedAt(), run.getUpdatedAt()
        );
    }

    // 按步骤顺序查出某次运行的全部轨迹记录并转成 DTO
    private List<StepTraceDto> loadTraces(UUID workspaceId, UUID runId) {
        // 查库并逐条映射为 StepTraceDto
        return stepTraceRepository.findByWorkspaceIdAndAgentRunIdOrderByStepOrderAsc(workspaceId, runId)
                .stream()
                .map(t -> new StepTraceDto(
                        t.getId(), t.getStepOrder(), t.getFromState(), t.getToState(),
                        t.getStepName(), t.getToolName(), t.getInputJson(), t.getOutputJson(),
                        t.getStatus(), t.getLatencyMs(), t.getErrorMessage(), t.getCreatedAt()
                ))
                .toList();
    }

    // 把审批单实体补上发起人姓名和审核管理员姓名，转成前端展示用的 ApprovalRequestDto
    private ApprovalRequestDto toApprovalDto(ApprovalRequest a) {
        // 反查发起员工的真实姓名（找不到时兜底显示 Workspace User）
        String requesterName = userRepository.findByIdAndWorkspaceId(a.getRequestedBy(), a.getWorkspaceId())
                .map(User::getFullName).orElse("Workspace User");
        // 若已审核，反查审核管理员的真实姓名
        String reviewerName = a.getDecidedBy() == null ? null
                : userRepository.findByIdAndWorkspaceId(a.getDecidedBy(), a.getWorkspaceId())
                .map(User::getFullName).orElse("Workspace Admin");
        // 组装完整审批卡片 DTO 返回
        return new ApprovalRequestDto(
                a.getId(), a.getAgentRunId(), a.getWorkspaceId(),
                a.getRequestedBy(), requesterName,
                a.getToolName(), a.getActionSummary(), a.getToolArgumentsJson(),
                a.getStatus(), a.getDecidedBy(), reviewerName,
                a.getDecisionComment(), a.getResultJson(), a.getCreatedAt(), a.getDecidedAt()
        );
    }

    // 安全地从 rag_search 输出字典里取出 RetrievedChunkDto 切片列表
    @SuppressWarnings("unchecked")
    private List<RetrievedChunkDto> extractRetrievedChunks(Map<String, Object> data) {
        // 取出 results 字段
        Object raw = data.get("results");
        // 确认是列表就安全强转返回
        if (raw instanceof List<?> list) {
            // 返回强转后的切片列表
            return (List<RetrievedChunkDto>) list;
        }
        // 取不到就返回空表
        return List.of();
    }

    // 安全地从 rag_search 输出字典里取出 CitationDto 引用卡片列表
    @SuppressWarnings("unchecked")
    private List<CitationDto> extractCitations(Map<String, Object> data) {
        // 取出 citations 字段
        Object raw = data.get("citations");
        // 确认是列表就安全强转返回
        if (raw instanceof List<?> list) {
            // 返回强转后的引用列表
            return (List<CitationDto>) list;
        }
        // 取不到就返回空表
        return List.of();
    }

    // 把存盘的引用卡片 JSON 字符串还原回 CitationDto 列表
    private List<CitationDto> parseCitations(String json) {
        // 空 JSON 返回空表
        if (json == null || json.isBlank()) return List.of();
        // 用 Jackson 反序列化列表
        List<CitationDto> parsed = jsonUtils.fromJson(json, new TypeReference<>() {});
        // 防 null 兜底返回空表
        return parsed != null ? parsed : List.of();
    }

    // 智能分辨一条回答是不是“彻底拒答”：有 [1][2] 实质引用、仅补充一句“某细节未详述”的不算拒答，防止误杀好引用！
    public static boolean isFullRefusalAnswer(String answer) {
        // 空回答当然算拒答
        if (answer == null || answer.isBlank()) {
            // 判定为拒答
            return true;
        }
        // 去掉首尾空白方便判断开头句式
        String trimmed = answer.trim();
        // 一开头就直接说“根据现有企业知识库资料，无法确认...”的，肯定是完整拒答
        if (trimmed.startsWith("根据现有企业知识库资料，无法确认")) {
            // 判定为拒答
            return true;
        }
        // 检查正文中是不是带有实质性的 [1]、[2] 知识库引用角标
        boolean hasInlineCitations = CITATION_REF_PATTERN.matcher(trimmed).find();
        // 只有在完全没带引用角标、且出现拒答关键词时，才判定为彻底拒答
        return !hasInlineCitations
                && (trimmed.contains("无法确认该问题") || trimmed.contains("根据现有企业知识库资料，无法确认"));
    }

    // 把知识库检索命中结果整理成一句话摘要（含命中条数、最高分以及最多 2 个来源文档标题）
    private String formatRagStepDetail(List<RetrievedChunkDto> chunks, double topScore, boolean grounded) {
        // 如果没命中切片或未通过防幻觉可信门槛，直接用清晰中文说明未命中高相关证据
        if (!grounded || chunks == null || chunks.isEmpty()) {
            // 返回无高相关证据提示
            return "未命中符合权限的高相关证据切片";
        }
        // 收集去重后的来源文档标题，最多展示前 2 篇保持界面安静好读
        LinkedHashSet<String> docTitles = new LinkedHashSet<>();
        // 遍历所有命中的知识切片提取文档标题
        for (RetrievedChunkDto c : chunks) {
            // 优先取文档标题，其次取文件名
            String label = (c.documentTitle() != null && !c.documentTitle().isBlank()) ? c.documentTitle() : c.fileName();
            // 非空时加入去重集合
            if (label != null && !label.isBlank()) {
                // 收录当前来源标题
                docTitles.add(label.trim());
            }
        }
        // 拼出“《文档1》《文档2》等”格式的来源短语
        StringBuilder sources = new StringBuilder();
        // 计数器控制最多展示 2 篇标题
        int shown = 0;
        // 逐篇拼接书名号
        for (String title : docTitles) {
            // 凑够 2 篇就停止，并在后面补个“等”字
            if (shown >= 2) {
                // 标明还有更多来源文档
                sources.append("等");
                // 结束拼接
                break;
            }
            // 给标题套上中文书名号
            sources.append("《").append(title).append("》");
            // 已展示数量加 1
            shown++;
        }
        // 按两位小数格式化最高分并拼出完整可读摘要
        String base = String.format(Locale.ROOT, "命中 %d 条切片（最高分 %.2f）", chunks.size(), topScore);
        // 有来源标题时附上来源列表
        return sources.isEmpty() ? base : base + "，来源：" + sources;
    }

    // 把多行工具输出压成简洁的单行步骤说明，避免把思考时间线撑得太高
    private String compactStepSummary(String text, int maxLen) {
        // 空文本兜底返回通用完成描述
        if (text == null || text.isBlank()) {
            // 返回默认说明
            return "工具已完成计算并返回结构化结果";
        }
        // 折叠换行与多余空格并清理首尾空白
        String oneLine = text.replaceAll("\\s+", " ").trim();
        // 超出长度上限就温柔截断并加省略号
        return oneLine.length() <= maxLen ? oneLine : oneLine.substring(0, maxLen) + "...";
    }

    // 安全把工具输出字典里的数字字段转成 double（非数字兜底返回 0.0）
    private double extractDouble(Object raw) {
        // 是数字类型就转 double，否则返回 0.0
        return raw instanceof Number n ? n.doubleValue() : 0.0;
    }

    // 安静休眠几毫秒的小助手，供工具重试退避间隔使用
    private void sleepQuietly(long ms) {
        // 尝试短暂休眠
        try {
            // 线程小憩指定毫秒
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // 休眠被打断时及时恢复中断标志
            Thread.currentThread().interrupt();
        }
    }
}