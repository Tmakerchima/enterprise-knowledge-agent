package com.enterprise.knowledge.agent;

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

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private final ChatService chatService;
    private final AccessControlService accessControl;

    public ChatController(ChatService chatService, AccessControlService accessControl) {
        this.chatService = chatService;
        this.accessControl = accessControl;
    }

    @PostMapping("/ask")
    public ResponseEntity<ChatAskResponse> ask(
            @Valid @RequestBody ChatAskRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(chatService.ask(principal, request, idempotencyKey));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @Valid @RequestBody ChatAskRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletResponse response
    ) {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        UserPrincipal principal = accessControl.requireCurrentUser();
        return chatService.stream(principal, request, idempotencyKey);
    }
}
