package com.enterprise.knowledge.agent;

// 引入提问请求/响应 DTO、安全认证服务、Servlet 响应对象以及 SSE 流式发射器
import com.enterprise.knowledge.agent.dto.AgentDtos.ChatAskRequest;
import com.enterprise.knowledge.agent.dto.AgentDtos.ChatAskResponse;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// AI 对话提问前台接口：同时支持“一次性等完整回答”和“打字机实时流式输出（SSE）”两种模式
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    // 背后负责会话管理与调度智能体执行的聊天服务
    private final ChatService chatService;
    // 负责识别登录身份的门禁权限服务
    private final AccessControlService accessControl;

    // 构造函数：注入聊天服务和权限服务
    public ChatController(ChatService chatService, AccessControlService accessControl) {
        // 保存聊天服务引用
        this.chatService = chatService;
        // 保存权限服务引用
        this.accessControl = accessControl;
    }

    // POST /api/v1/chat/ask：同步问答入口，支持通过 Idempotency-Key 请求头防重提交
    @PostMapping("/ask")
    public ResponseEntity<ChatAskResponse> ask(
            @Valid @RequestBody ChatAskRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        // 核验 JWT 通行证获取当前员工信息
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行完整智能体问答流程并返回结果
        return ResponseEntity.ok(chatService.ask(principal, request, idempotencyKey));
    }

    // POST /api/v1/chat/stream：SSE 实时流式问答入口，边查资料边向浏览器推送状态、引用和打字机文字
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @Valid @RequestBody ChatAskRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletResponse response
    ) {
        // 告诉浏览器和中间代理千万别缓存这个实时事件流
        response.setHeader("Cache-Control", "no-cache");
        // 告诉 Nginx/反向代理关闭缓冲，收到一个字立刻发给用户，不要攒着
        response.setHeader("X-Accel-Buffering", "no");
        // 核验当前登录用户身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 启动异步流式问答并立刻把 SSE 通道交给前端监听
        return chatService.stream(principal, request, idempotencyKey);
    }
}