package com.enterprise.knowledge.agent;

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

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final AgentExecutionService agentExecutionService;
    private final IdempotencyService idempotencyService;
    private final AiUsageService aiUsageService;
    private final JsonUtils jsonUtils;
    private final AccessControlService accessControl;
    private final Executor streamExecutor;

    public ChatService(ConversationRepository conversationRepository,
                       MessageRepository messageRepository,
                       AgentExecutionService agentExecutionService,
                       IdempotencyService idempotencyService,
                       AiUsageService aiUsageService,
                       JsonUtils jsonUtils,
                       AccessControlService accessControl,
                       @Qualifier("streamTaskExecutor") Executor streamExecutor) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.agentExecutionService = agentExecutionService;
        this.idempotencyService = idempotencyService;
        this.aiUsageService = aiUsageService;
        this.jsonUtils = jsonUtils;
        this.accessControl = accessControl;
        this.streamExecutor = streamExecutor;
    }

    @Transactional(readOnly = true)
    public List<ConversationSummary> listConversations(UserPrincipal principal) {
        List<Conversation> conversations = conversationRepository
                .findByWorkspaceIdAndUserIdOrderByUpdatedAtDesc(principal.workspaceId(), principal.userId());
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

    @Transactional
    public ConversationSummary createConversation(UserPrincipal principal, CreateConversationRequest req) {
        Conversation conv = new Conversation();
        conv.setWorkspaceId(principal.workspaceId());
        conv.setUserId(principal.userId());
        String title = (req != null && req.title() != null && !req.title().isBlank())
                ? req.title().trim() : "新对话";
        conv.setTitle(truncateTitle(title));
        conv = conversationRepository.save(conv);
        return new ConversationSummary(conv.getId(), conv.getTitle(), 0L, conv.getCreatedAt(), conv.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public ConversationDetail getConversation(UserPrincipal principal, UUID conversationId) {
        Conversation conv = requireOwnedConversation(principal, conversationId);
        List<ChatMessageDto> messages = messageRepository
                .findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(principal.workspaceId(), conversationId)
                .stream()
                .map(this::toMessageDto)
                .toList();
        return new ConversationDetail(conv.getId(), conv.getTitle(), conv.getCreatedAt(), conv.getUpdatedAt(), messages);
    }

    @Transactional
    public ConversationSummary updateConversation(UserPrincipal principal, UUID conversationId, UpdateConversationRequest req) {
        Conversation conv = requireOwnedConversation(principal, conversationId);
        conv.setTitle(truncateTitle(req.title().trim()));
        conv = conversationRepository.save(conv);
        long count = messageRepository.countByWorkspaceIdAndConversationId(principal.workspaceId(), conversationId);
        return new ConversationSummary(conv.getId(), conv.getTitle(), count, conv.getCreatedAt(), conv.getUpdatedAt());
    }

    @Transactional
    public void deleteConversation(UserPrincipal principal, UUID conversationId) {
        Conversation conv = requireOwnedConversation(principal, conversationId);
        messageRepository.deleteByWorkspaceIdAndConversationId(principal.workspaceId(), conversationId);
        conversationRepository.delete(conv);
    }

    public ChatAskResponse ask(UserPrincipal principal, ChatAskRequest request, String headerIdempotencyKey) {
        // Validate workspace scope up-front so non-GLOBAL_ADMIN requesting another tenant gets immediate 403
        accessControl.resolveTargetWorkspaceScope(principal, request.workspaceId());

        String effectiveKey = (headerIdempotencyKey != null && !headerIdempotencyKey.isBlank())
                ? headerIdempotencyKey.trim()
                : (request.idempotencyKey() != null && !request.idempotencyKey().isBlank() ? request.idempotencyKey().trim() : null);

        String fingerprint = (request.conversationId() == null ? "" : request.conversationId().toString())
                + "|" + request.message().trim()
                + "|" + (request.retrievalMode() == null ? "HYBRID" : request.retrievalMode().name())
                + "|" + (request.topK() == null ? 5 : request.topK())
                + "|" + (request.workspaceId() == null ? "" : request.workspaceId().toString());

        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), effectiveKey,
                "POST:/api/v1/chat/ask", fingerprint, ChatAskResponse.class);
        if (replay.isPresent()) {
            return replay.get().body();
        }

        Conversation conversation = resolveOrCreateConversation(principal, request.conversationId(), request.message());
        saveUserMessage(principal.workspaceId(), conversation, request.message());

        ChatAskResponse response = agentExecutionService.executeRun(
                principal, conversation, request.message().trim(),
                request.retrievalMode(), request.topK(), request.workspaceId(), effectiveKey,
                false, AgentEventListener.NO_OP
        );

        idempotencyService.saveRecord(
                principal.workspaceId(), principal.userId(), effectiveKey,
                "POST:/api/v1/chat/ask", fingerprint, 200, response);

        return response;
    }

    public SseEmitter stream(UserPrincipal principal, ChatAskRequest request, String headerIdempotencyKey) {
        // Validate workspace scope up-front before opening SSE stream
        accessControl.resolveTargetWorkspaceScope(principal, request.workspaceId());

        SseEmitter emitter = new SseEmitter(180_000L);
        String effectiveKey = (headerIdempotencyKey != null && !headerIdempotencyKey.isBlank())
                ? headerIdempotencyKey.trim()
                : request.idempotencyKey();

        Conversation conversation = resolveOrCreateConversation(principal, request.conversationId(), request.message());
        saveUserMessage(principal.workspaceId(), conversation, request.message());

        streamExecutor.execute(() -> {
            try {
                AgentEventListener listener = new AgentEventListener() {
                    @Override
                    public void onStatus(UUID runId, UUID conversationId, AgentRunState state, String stepName, String message) {
                        sendEvent(emitter, "status", Map.of(
                                "runId", runId.toString(),
                                "conversationId", conversationId.toString(),
                                "state", state.name(),
                                "stepName", stepName,
                                "message", message
                        ));
                    }

                    @Override
                    public void onCitations(UUID runId, boolean grounded, List<CitationDto> citations) {
                        sendEvent(emitter, "citations", Map.of(
                                "runId", runId.toString(),
                                "grounded", grounded,
                                "citations", citations
                        ));
                    }

                    @Override
                    public void onToken(UUID runId, String delta) {
                        sendEvent(emitter, "token", Map.of(
                                "runId", runId.toString(),
                                "delta", delta
                        ));
                    }

                    @Override
                    public void onApprovalRequired(UUID runId, ApprovalRequestDto approval) {
                        sendEvent(emitter, "approval_required", Map.of(
                                "runId", runId.toString(),
                                "approval", approval
                        ));
                    }
                };

                ChatAskResponse response = agentExecutionService.executeRun(
                        principal, conversation, request.message().trim(),
                        request.retrievalMode(), request.topK(), request.workspaceId(), effectiveKey,
                        true, listener
                );
                sendEvent(emitter, "done", response);
                emitter.complete();
            } catch (ApiException ex) {
                sendEvent(emitter, "error", Map.of(
                        "code", ex.getCode(),
                        "message", ex.getMessage()
                ));
                emitter.complete();
            } catch (Exception ex) {
                log.error("SSE chat stream error: {}", ex.getMessage(), ex);
                sendEvent(emitter, "error", Map.of(
                        "code", "INTERNAL_ERROR",
                        "message", ex.getMessage() != null ? ex.getMessage() : "Streaming error"
                ));
                emitter.complete();
            }
        });

        return emitter;
    }

    private Conversation resolveOrCreateConversation(UserPrincipal principal, UUID conversationId, String initialMessage) {
        if (conversationId != null) {
            return requireOwnedConversation(principal, conversationId);
        }
        Conversation conv = new Conversation();
        conv.setWorkspaceId(principal.workspaceId());
        conv.setUserId(principal.userId());
        conv.setTitle(truncateTitle(initialMessage));
        return conversationRepository.save(conv);
    }

    private Conversation requireOwnedConversation(UserPrincipal principal, UUID conversationId) {
        if (principal.isAdmin()) {
            return conversationRepository.findByIdAndWorkspaceId(conversationId, principal.workspaceId())
                    .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));
        }
        return conversationRepository.findByIdAndWorkspaceIdAndUserId(conversationId, principal.workspaceId(), principal.userId())
                .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));
    }

    private void saveUserMessage(UUID workspaceId, Conversation conversation, String content) {
        Message msg = new Message();
        msg.setWorkspaceId(workspaceId);
        msg.setConversationId(conversation.getId());
        msg.setRole(MessageRole.USER);
        msg.setContent(content.trim());
        msg.setGrounded(true);
        msg.setTokenCount(aiUsageService.estimateTokens(content));
        messageRepository.save(msg);
        conversation.setUpdatedAt(Instant.now());
        conversationRepository.save(conversation);
    }

    private ChatMessageDto toMessageDto(Message m) {
        List<CitationDto> citations = (m.getCitationsJson() == null || m.getCitationsJson().isBlank())
                ? List.of()
                : jsonUtils.fromJson(m.getCitationsJson(), new TypeReference<>() {});
        return new ChatMessageDto(
                m.getId(), m.getRole(), m.getContent(), m.isGrounded(),
                citations != null ? citations : List.of(), m.getAgentRunId(), m.getCreatedAt()
        );
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object payload) {
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(jsonUtils.toJson(payload), MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ignored) {
            // Client disconnected
        }
    }

    private String truncateTitle(String text) {
        if (text == null || text.isBlank()) return "新对话";
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= 48 ? cleaned : cleaned.substring(0, 48) + "...";
    }
}
