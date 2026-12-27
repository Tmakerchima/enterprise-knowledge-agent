package com.enterprise.knowledge.agent;

// 引入事件监听器、聊天 DTO、用量服务、异常、JSON 工具、数据库实体/仓库、安全服务与 SSE 流式发射器
import com.enterprise.knowledge.agent.AgentExecutionService.AgentEventListener;
import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.domain.entity.Conversation;
import com.enterprise.knowledge.domain.entity.Message;
import com.enterprise.knowledge.domain.enums.AgentRunState;
import com.enterprise.knowledge.domain.enums.MessageRole;
import com.enterprise.knowledge.rag.dto.RagDtos.CitationDto;
import com.enterprise.knowledge.repository.ConversationRepository;
import com.enterprise.knowledge.repository.MessageRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;

// 聊天与会话大管家：管对话的增删改查、防重幂等、把用户消息落库，并负责驱动同步问答和 SSE 流式推送
@Service
public class ChatService {

    // 日志记录器，用来记流式推送里的意外错误
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    // 读写对话主表的数据库仓库
    private final ConversationRepository conversationRepository;
    // 读写对话消息明细表的数据库仓库
    private final MessageRepository messageRepository;
    // 核心智能体执行引擎，真正负责规划、查库、调工具和生成回答
    private final AgentExecutionService agentExecutionService;
    // 防重提交幂等服务
    private final IdempotencyService idempotencyService;
    // 估算消息 Token 数量的用量服务
    private final AiUsageService aiUsageService;
    // JSON 编解码小工具
    private final JsonUtils jsonUtils;
    // 租户范围和权限门禁检查服务
    private final AccessControlService accessControl;
    // 专门用来异步跑 SSE 流式问答的后台线程池
    private final Executor streamExecutor;

    // 构造函数：注入会话仓库、消息仓库、智能体引擎、幂等服务与流式线程池
    public ChatService(ConversationRepository conversationRepository,
                       MessageRepository messageRepository,
                       AgentExecutionService agentExecutionService,
                       IdempotencyService idempotencyService,
                       AiUsageService aiUsageService,
                       JsonUtils jsonUtils,
                       AccessControlService accessControl,
                       @Qualifier("streamTaskExecutor") Executor streamExecutor) {
        // 保存对话仓库引用
        this.conversationRepository = conversationRepository;
        // 保存消息仓库引用
        this.messageRepository = messageRepository;
        // 保存智能体执行引擎引用
        this.agentExecutionService = agentExecutionService;
        // 保存幂等服务引用
        this.idempotencyService = idempotencyService;
        // 保存用量估算服务引用
        this.aiUsageService = aiUsageService;
        // 保存 JSON 工具引用
        this.jsonUtils = jsonUtils;
        // 保存权限门禁服务引用
        this.accessControl = accessControl;
        // 保存流式专用线程池引用
        this.streamExecutor = streamExecutor;
    }

    // 列出当前用户在本公司里的全部历史对话，按最近活跃时间从新到旧排序
    @Transactional(readOnly = true)
    public List<ConversationSummary> listConversations(UserPrincipal principal) {
        // 按租户和用户双隔离查出对话列表
        List<Conversation> conversations = conversationRepository
                .findByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(principal.workspaceId(), principal.userId());
        // 为每场对话顺手查出消息条数并转成前端需要的简介卡片
        return conversations.stream()
                .map(c -> new ConversationSummary(
                        c.getId(),
                        c.getTitle(),
                        messageRepository.countByWorkspaceIdAndConversationId(principal.workspaceId(), c.getId()),
                        c.getCreatedAt(),
                        c.getUpdatedAt()
                ))
                .toList();
    }

    // 创建一场新的对话，没写标题时自动起名叫“新对话”
    @Transactional
    public ConversationSummary createConversation(UserPrincipal principal, CreateConversationRequest req) {
        // 构造新的对话实体
        Conversation conv = new Conversation();
        // 绑定所属公司租户 ID
        conv.setWorkspaceId(principal.workspaceId());
        // 绑定发起人用户 ID
        conv.setUserId(principal.userId());
        // 有自定义标题就用自定义标题，否则默认“新对话”
        String title = (req != null && req.title() != null && !req.title().isBlank())
                ? req.title().trim() : "新对话";
        // 超长标题自动裁短以保持侧边栏美观
        conv.setTitle(truncateTitle(title));
        // 保存入库拿到自动生成的 ID 和时间戳
        conv = conversationRepository.save(conv);
        // 返回 0 条消息的新对话简介
        return new ConversationSummary(conv.getId(), conv.getTitle(), 0L, conv.getCreatedAt(), conv.getUpdatedAt());
    }

    // 打开某场历史对话：先检查归属权，再按发送顺序加载全部历史消息和引用卡片
    @Transactional(readOnly = true)
    public ConversationDetail getConversation(UserPrincipal principal, UUID conversationId) {
        // 严格确认这场对话存在且属于当前用户（或同租户管理员）
        Conversation conv = requireOwnedConversation(principal, conversationId);
        // 按时间正序查出所有历史聊天消息并转换格式
        List<ChatMessageDto> messages = messageRepository
                .findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(principal.workspaceId(), conversationId)
                .stream()
                .map(this::toMessageDto)
                .toList();
        // 打包返回对话详情
        return new ConversationDetail(conv.getId(), conv.getTitle(), conv.getCreatedAt(), conv.getUpdatedAt(), messages);
    }

    // 给已有对话修改标题
    @Transactional
    public ConversationSummary updateConversation(UserPrincipal principal, UUID conversationId, UpdateConversationRequest req) {
        // 先校验对话归属权
        Conversation conv = requireOwnedConversation(principal, conversationId);
        // 清理并裁短新标题
        conv.setTitle(truncateTitle(req.title().trim()));
        // 落库保存修改
        conv = conversationRepository.save(conv);
        // 查出当前消息总数用于刷新简介卡
        long count = messageRepository.countByWorkspaceIdAndConversationId(principal.workspaceId(), conversationId);
        // 返回更新后的对话简介
        return new ConversationSummary(conv.getId(), conv.getTitle(), count, conv.getCreatedAt(), conv.getUpdatedAt());
    }

    // 删除一场对话以及它底下的所有历史消息
    @Transactional
    public void deleteConversation(UserPrincipal principal, UUID conversationId) {
        // 先校验对话归属权，防误删别人对话
        Conversation conv = requireOwnedConversation(principal, conversationId);
        // 先清空该对话里的所有消息行
        messageRepository.deleteByWorkspaceIdAndConversationId(principal.workspaceId(), conversationId);
        // 再删除对话主记录
        conversationRepository.delete(conv);
    }

    // 同步问答总入口：先做权限预检 -> 查幂等防重 -> 建或找对话 -> 存提问 -> 跑智能体 -> 记幂等账本
    public ChatAskResponse ask(UserPrincipal principal, ChatAskRequest request, String headerIdempotencyKey) {
        // 门禁前置：非全球管理员若企图指定别家公司的 workspaceId，立刻 403 挡回去
        accessControl.resolveTargetWorkspaceScope(principal, request.workspaceId());

        // 优先取请求头里的 Idempotency-Key，其次取请求体里的幂等键
        String effectiveKey = (headerIdempotencyKey != null && !headerIdempotencyKey.isBlank())
                ? headerIdempotencyKey.trim()
                : (request.idempotencyKey() != null && !request.idempotencyKey().isBlank() ? request.idempotencyKey().trim() : null);

        // 把这次提问的核心参数拼成唯一请求指纹，用于防止同一个键提交不同内容
        String fingerprint = (request.conversationId() == null ? "" : request.conversationId().toString())
                + "|" + request.message().trim()
                + "|" + (request.retrievalMode() == null ? "HYBRID" : request.retrievalMode().name())
                + "|" + (request.topK() == null ? 5 : request.topK())
                + "|" + (request.workspaceId() == null ? "" : request.workspaceId().toString());

        // 检查是不是重复提交的旧请求；命中就直接原样重放上次回答
        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), effectiveKey,
                "POST:/api/v1/chat/ask", fingerprint, ChatAskResponse.class);
        // 有缓存结果就直接返回
        if (replay.isPresent()) {
            // 返回重放的回答包
            return replay.get().body();
        }

        // 找到已有对话，或者用首句提问自动开一场新对话
        Conversation conversation = resolveOrCreateConversation(principal, request.conversationId(), request.message());
        // 先把用户的提问作为 USER 消息安全落库
        saveUserMessage(principal.workspaceId(), conversation, request.message());

        // 交给智能体执行引擎跑完规划、验参、检索/工具调用和回答生成全流程
        ChatAskResponse response = agentExecutionService.executeRun(
                principal, conversation, request.message().trim(),
                request.retrievalMode(), request.topK(), request.workspaceId(), effectiveKey,
                false, AgentEventListener.NO_OP
        );

        // 把这次回答写入幂等账本，防手抖重发
        idempotencyService.saveRecord(
                principal.workspaceId(), principal.userId(), effectiveKey,
                "POST:/api/v1/chat/ask", fingerprint, 200, response);

        // 返回完整同步问答结果
        return response;
    }

    // SSE 实时流式问答入口：立刻返回一条长连接管道，后台线程秒发首帧并实时推送思考步骤、推理流、引用和打字机文字
    public SseEmitter stream(UserPrincipal principal, ChatAskRequest request, String headerIdempotencyKey) {
        // 建流之前先做租户范围安检，越权直接 403 拒绝开流
        accessControl.resolveTargetWorkspaceScope(principal, request.workspaceId());

        // 创建最长存活 180 秒（3 分钟）的 SSE 事件流发射器
        SseEmitter emitter = new SseEmitter(180_000L);
        // 整理生效的幂等键
        String effectiveKey = (headerIdempotencyKey != null && !headerIdempotencyKey.isBlank())
                ? headerIdempotencyKey.trim()
                : request.idempotencyKey();

        // 把建会话、存消息和耗时推理全部丢到异步线程池，首行立刻发首包防代理缓冲
        streamExecutor.execute(() -> {
            // 捕获所有业务或系统异常并转成前端能看懂的 error SSE 事件
            try {
                // 第一毫秒立刻冲出首包 SSE 事件，既防止反向代理缓冲，又让前端准确保留真实的连接/冷启动耗时
                Map<String, Object> initialPlanPayload = new LinkedHashMap<>();
                // 此时任务尚未落库，runId 先留空
                initialPlanPayload.put("runId", null);
                // 若前端带了已有对话编号就原样回传，否则留空
                initialPlanPayload.put("conversationId", request.conversationId() != null ? request.conversationId().toString() : null);
                // 直接预热 plan_execution 步骤，后续规划完成后按同 stepId 原地更新为 done
                initialPlanPayload.put("stepId", "plan_execution");
                // 状态进入 PLANNING
                initialPlanPayload.put("state", AgentRunState.PLANNING.name());
                // 友好展示给用户的步骤标题
                initialPlanPayload.put("title", "理解问题并规划步骤");
                // 说明正在载入对话上下文并分析提问意图
                initialPlanPayload.put("detail", "分析提问意图、租户权限范围与候选工具...");
                // 标记规划步骤正在运行中
                initialPlanPayload.put("status", "running");
                // 无工具名
                initialPlanPayload.put("toolName", null);
                // 尚未结束，耗时留空
                initialPlanPayload.put("durationMs", null);
                // 立即推送首帧 step 事件刷新网络缓冲
                sendEvent(emitter, "step", initialPlanPayload);

                // 先准备好对话并把用户提问安全落库
                Conversation conversation = resolveOrCreateConversation(principal, request.conversationId(), request.message());
                // 落库保存用户消息
                saveUserMessage(principal.workspaceId(), conversation, request.message());

                // 打造一个事件监听器，把智能体每一步细粒度动态实时翻译成 SSE 事件推向浏览器
                AgentEventListener listener = new AgentEventListener() {
                    // 状态切换时推送向后兼容的 status 事件（如“正在检索知识库...”）
                    @Override
                    public void onStatus(UUID runId, UUID conversationId, AgentRunState state, String stepName, String message) {
                        // 发送状态进度事件
                        sendEvent(emitter, "status", Map.of(
                                "runId", runId.toString(),
                                "conversationId", conversationId.toString(),
                                "state", state.name(),
                                "stepName", stepName,
                                "message", message
                        ));
                    }

                    // 智能体每个思考/执行阶段开始或结束时推送细粒度 step 事件（含标题、详情与毫秒耗时）
                    @Override
                    public void onStep(UUID runId, UUID conversationId, String stepId, AgentRunState state,
                                       String title, String detail, String status, String toolName, Long durationMs) {
                        // 用 LinkedHashMap 组装支持空值字段的 JSON 字典，避免 Map.of 空指针
                        Map<String, Object> payload = new LinkedHashMap<>();
                        // 填入运行任务编号
                        payload.put("runId", runId != null ? runId.toString() : null);
                        // 填入所属对话编号
                        payload.put("conversationId", conversationId != null ? conversationId.toString() : null);
                        // 填入步骤唯一标识（前端按此原地更新 running -> done）
                        payload.put("stepId", stepId);
                        // 填入对应的状态机节点名称
                        payload.put("state", state != null ? state.name() : null);
                        // 填入通俗易懂的中文步骤标题
                        payload.put("title", title);
                        // 填入当前步骤的具体说明或命中摘要
                        payload.put("detail", detail);
                        // 填入步骤状态（running / done / failed）
                        payload.put("status", status);
                        // 填入关联工具名（可选）
                        payload.put("toolName", toolName);
                        // 填入步骤真实耗时毫秒数（可选）
                        payload.put("durationMs", durationMs);
                        // 立即推送细粒度 step 事件给前端时间线卡片
                        sendEvent(emitter, "step", payload);
                    }

                    // 检索出参考来源后立刻推送 citations 事件，让前端提前点亮引用卡片
                    @Override
                    public void onCitations(UUID runId, boolean grounded, List<CitationDto> citations) {
                        // 发送引用出处事件
                        sendEvent(emitter, "citations", Map.of(
                                "runId", runId.toString(),
                                "grounded", grounded,
                                "citations", citations
                        ));
                    }

                    // 大模型输出深度推理草稿时推送 reasoning 事件，与正式回答正文分离展示
                    @Override
                    public void onReasoning(UUID runId, String delta) {
                        // 推送实时思考碎片事件
                        sendEvent(emitter, "reasoning", Map.of(
                                "runId", runId.toString(),
                                "delta", delta
                        ));
                    }

                    // 大模型每吐出几个字，立刻推送 token 事件实现丝滑打字机效果
                    @Override
                    public void onToken(UUID runId, String delta) {
                        // 发送增量文字碎片事件
                        sendEvent(emitter, "token", Map.of(
                                "runId", runId.toString(),
                                "delta", delta
                        ));
                    }

                    // 遇到敏感操作暂停时推送 approval_required 事件，弹出管理员审批卡
                    @Override
                    public void onApprovalRequired(UUID runId, ApprovalRequestDto approval) {
                        // 发送待审批卡片事件
                        sendEvent(emitter, "approval_required", Map.of(
                                "runId", runId.toString(),
                                "approval", approval
                        ));
                    }
                };

                // 开启 streaming=true 运行智能体全流程
                ChatAskResponse response = agentExecutionService.executeRun(
                        principal, conversation, request.message().trim(),
                        request.retrievalMode(), request.topK(), request.workspaceId(), effectiveKey,
                        true, listener
                );
                // 一切就绪后发送最终 done 事件带上完整汇总包
                sendEvent(emitter, "done", response);
                // 正常关闭 SSE 连接
                emitter.complete();
            } catch (ApiException ex) {
                // 已知业务异常（如 AI_NOT_CONFIGURED、参数校验错）通过 error 事件优雅告诉前端
                sendEvent(emitter, "error", Map.of(
                        "code", ex.getCode(),
                        "message", ex.getMessage()
                ));
                // 结束流式通道
                emitter.complete();
            } catch (Exception ex) {
                // 未预期系统异常先写日志，再发 error 事件防止前端一直转圈
                log.error("SSE chat stream error: {}", ex.getMessage(), ex);
                // 推送通用内部错误事件
                sendEvent(emitter, "error", Map.of(
                        "code", "INTERNAL_ERROR",
                        "message", ex.getMessage() != null ? ex.getMessage() : "Streaming error"
                ));
                // 结束流式通道
                emitter.complete();
            }
        });

        // 立刻把流发射器返回给 Spring MVC 建立长连接
        return emitter;
    }

    // 如果前端传了 conversationId 就找老对话，没传就拿首句提问当标题自动开新对话
    private Conversation resolveOrCreateConversation(UserPrincipal principal, UUID conversationId, String initialMessage) {
        // 有对话 ID 时核验归属后复用
        if (conversationId != null) {
            // 查找并校验老对话
            return requireOwnedConversation(principal, conversationId);
        }
        // 没有对话 ID 时新建一场对话
        Conversation conv = new Conversation();
        // 绑定公司租户 ID
        conv.setWorkspaceId(principal.workspaceId());
        // 绑定发起人用户 ID
        conv.setUserId(principal.userId());
        // 用用户的第一句话自动截出对话标题
        conv.setTitle(truncateTitle(initialMessage));
        // 落库保存并返回
        return conversationRepository.save(conv);
    }

    // 严格核验对话归属：本公司管理员可看同公司对话，普通员工只能碰自己的对话
    private Conversation requireOwnedConversation(UserPrincipal principal, UUID conversationId) {
        // 管理员允许按租户 ID 查找本公司内任意对话
        if (principal.isAdmin()) {
            // 按对话 ID + 租户 ID 查库，找不到就报 404
            return conversationRepository.findByIdAndWorkspaceId(conversationId, principal.workspaceId())
                    .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));
        }
        // 普通员工必须同时匹配对话 ID、租户 ID 和本人用户 ID
        return conversationRepository.findByIdAndWorkspaceIdAndUserId(conversationId, principal.workspaceId(), principal.userId())
                .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));
    }

    // 把用户刚发出的问题存进 messages 表，并顺手刷新对话的最后活跃时间
    private void saveUserMessage(UUID workspaceId, Conversation conversation, String content) {
        // 构造一条 USER 角色消息实体
        Message msg = new Message();
        // 绑定公司租户 ID
        msg.setWorkspaceId(workspaceId);
        // 绑定所属对话 ID
        msg.setConversationId(conversation.getId());
        // 标记发言人为用户
        msg.setRole(MessageRole.USER);
        // 存入清理过首尾空格的提问正文
        msg.setContent(content.trim());
        // 用户提问本身默认标记 grounded=true
        msg.setGrounded(true);
        // 估算并记下这条提问的 Token 数
        msg.setTokenCount(aiUsageService.estimateTokens(content));
        // 保存消息入库
        messageRepository.save(msg);
        // 刷新对话的最后更新时间让它排到侧边栏最顶上
        conversation.setUpdatedAt(Instant.now());
        // 保存对话主表时间变更
        conversationRepository.save(conversation);
    }

    // 把数据库里的 Message 实体转换成前端展示用的气泡对象（顺带把引用 JSON 还原回列表）
    private ChatMessageDto toMessageDto(Message m) {
        // 有保存引用 JSON 就反序列化成列表，否则给空列表
        List<CitationDto> citations = (m.getCitationsJson() == null || m.getCitationsJson().isBlank())
                ? List.of()
                : jsonUtils.fromJson(m.getCitationsJson(), new TypeReference<>() {});
        // 组装并返回气泡 DTO
        return new ChatMessageDto(
                m.getId(), m.getRole(), m.getContent(), m.isGrounded(),
                citations != null ? citations : List.of(), m.getAgentRunId(), m.getCreatedAt()
        );
    }

    // 安全地向 SSE 管道里推送一个命名 JSON 事件；如果浏览器已经关掉了页面就安静忽略
    private void sendEvent(SseEmitter emitter, String eventName, Object payload) {
        // 尝试发送事件帧
        try {
            // 打包事件名和 JSON 数据发往浏览器
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(jsonUtils.toJson(payload), MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ignored) {
            // 用户中途关闭页面或断网时静默忽略，不把后台日志刷红
        }
    }

    // 把对话标题整理成干净的单行文字，最多留 48 字防止侧边栏变形
    private String truncateTitle(String text) {
        // 空内容兜底叫“新对话”
        if (text == null || text.isBlank()) return "新对话";
        // 把换行和多余空格折叠成单个空格
        String cleaned = text.replaceAll("\\s+", " ").trim();
        // 超过 48 字就截取并补省略号
        return cleaned.length() <= 48 ? cleaned : cleaned.substring(0, 48) + "...";
    }
}