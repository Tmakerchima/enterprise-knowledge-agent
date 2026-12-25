package com.enterprise.knowledge.agent;

import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private final ChatService chatService;
    private final AccessControlService accessControl;

    public ConversationController(ChatService chatService, AccessControlService accessControl) {
        this.chatService = chatService;
        this.accessControl = accessControl;
    }

    @GetMapping
    public ResponseEntity<List<ConversationSummary>> list() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(chatService.listConversations(principal));
    }

    @PostMapping
    public ResponseEntity<ConversationSummary> create(@RequestBody(required = false) CreateConversationRequest request) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(chatService.createConversation(principal, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ConversationDetail> get(@PathVariable UUID id) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(chatService.getConversation(principal, id));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ConversationSummary> update(@PathVariable UUID id,
                                                      @Valid @RequestBody UpdateConversationRequest request) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(chatService.updateConversation(principal, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        chatService.deleteConversation(principal, id);
        return ResponseEntity.noContent().build();
    }
}
