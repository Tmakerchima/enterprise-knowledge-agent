package com.enterprise.knowledge.agent;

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
@Service
public class AgentExecutionService {

    private static final Logger log = LoggerFactory.getLogger(AgentExecutionService.class);
    private static final Pattern CITATION_REF_PATTERN = Pattern.compile("\\[\\d+]");

    private final AgentStateMachine stateMachine;
    private final AgentPlanner planner;
    private final ToolRegistry toolRegistry;
    private final ToolArgumentValidator argumentValidator;
    private final PromptBuilder promptBuilder;
    private final AiModelClient aiModelClient;
    private final AiUsageService aiUsageService;
    private final AppProperties appProperties;
    private final JsonUtils jsonUtils;
    private final AccessControlService accessControl;

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final AgentRunRepository agentRunRepository;
    private final AgentStepTraceRepository stepTraceRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final UserRepository userRepository;

    private final ConcurrentHashMap<UUID, AtomicBoolean> activeInterruptFlags = new ConcurrentHashMap<>();
    private final ExecutorService toolExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "agent-tool-exec");
        t.setDaemon(true);
        return t;
    });

    public AgentExecutionService(AgentStateMachine stateMachine,
                                 AgentPlanner planner,
                                 ToolRegistry toolRegistry,
                                 ToolArgumentValidator argumentValidator,
                                 PromptBuilder promptBuilder,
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
        this.stateMachine = stateMachine;
        this.planner = planner;
        this.toolRegistry = toolRegistry;
        this.argumentValidator = argumentValidator;
        this.promptBuilder = promptBuilder;
        this.aiModelClient = aiModelClient;
        this.aiUsageService = aiUsageService;
        this.appProperties = appProperties;
        this.jsonUtils = jsonUtils;
        this.accessControl = accessControl;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.agentRunRepository = agentRunRepository;
        this.stepTraceRepository = stepTraceRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.userRepository = userRepository;
    }

    public interface AgentEventListener {
        default void onStatus(UUID runId, UUID conversationId, AgentRunState state, String stepName, String message) {}
        default void onCitations(UUID runId, boolean grounded, List<CitationDto> citations) {}
        default void onToken(UUID runId, String delta) {}
        default void onApprovalRequired(UUID runId, ApprovalRequestDto approval) {}
        AgentEventListener NO_OP = new AgentEventListener() {};
    }

    public record AgentCheckpoint(
            AgentRunState resumeTargetState,
            AgentPlan plan,
            RetrievalMode retrievalMode,
            int topK,
            boolean grounded,
            List<RetrievedChunkDto> retrievedChunks,
            List<CitationDto> citations,
            String toolOutputSummary,
            int lastStepOrder
    ) {}

    public ChatAskResponse executeRun(UserPrincipal principal,
                                      Conversation conversation,
                                      String userMessage,
                                      RetrievalMode requestedMode,
                                      Integer requestedTopK,
                                      UUID requestedWorkspaceId,
                                      String idempotencyKey,
                                      boolean streaming,
                                      AgentEventListener listener) {
        AgentEventListener cb = listener != null ? listener : AgentEventListener.NO_OP;
        accessControl.resolveTargetWorkspaceScope(principal, requestedWorkspaceId);
        long runStart = System.currentTimeMillis();
        RetrievalMode mode = requestedMode != null ? requestedMode : RetrievalMode.HYBRID;
        int topK = requestedTopK != null ? Math.max(1, Math.min(20, requestedTopK)) : appProperties.getRag().getDefaultTopK();

        AgentRun run = new AgentRun();
        run.setWorkspaceId(principal.workspaceId());
        run.setUserId(principal.userId());
        run.setConversationId(conversation.getId());
        run.setIdempotencyKey(idempotencyKey);
        run.setQueryText(userMessage);
        run.setState(AgentRunState.CREATED);
        run.setCurrentStep("created");
        run = agentRunRepository.save(run);

        AtomicBoolean interruptFlag = new AtomicBoolean(false);
        activeInterruptFlags.put(run.getId(), interruptFlag);
        AtomicInteger stepCounter = new AtomicInteger(0);

        List<RetrievedChunkDto> retrievedChunks = new ArrayList<>();
        List<CitationDto> citations = new ArrayList<>();
        boolean grounded = false;
        String toolOutputSummary = null;
        AgentPlan plan = null;

        try {
            // 1. PLANNING
            long planStart = System.currentTimeMillis();
            AgentRunState from = transitionAndSave(run, AgentRunState.PLANNING, "plan_execution", cb, "正在分析意图与规划工具调用...");
            plan = planner.plan(userMessage, mode, topK);
            run.setPlanJson(jsonUtils.toJson(plan));
            agentRunRepository.save(run);
            recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.PLANNING,
                    "plan_execution", plan.primaryTool(),
                    Map.of("message", userMessage, "mode", mode.name(), "topK", topK),
                    Map.of("primaryTool", plan.primaryTool(), "alsoRunRagSearch", plan.alsoRunRagSearch(), "rationale", plan.rationale()),
                    "SUCCEEDED", 0, System.currentTimeMillis() - planStart, null);

            if (checkInterrupt(run, interruptFlag)) {
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        AgentRunState.PLANNING, plan, mode, topK, false, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 2. TOOL_VALIDATION (JSON Schema validation BEFORE any tool execution!)
            long valStart = System.currentTimeMillis();
            AgentRunState fromPlan = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", cb,
                    "正在校验工具参数 Schema (" + plan.primaryTool() + ")...");
            AgentTool primaryTool = toolRegistry.getRequired(plan.primaryTool());
            try {
                argumentValidator.validate(primaryTool, plan.toolArguments());
                recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(),
                        plan.toolArguments(), Map.of("valid", true, "sensitive", primaryTool.sensitive()),
                        "SUCCEEDED", 0, System.currentTimeMillis() - valStart, null);
            } catch (ToolValidationException ex) {
                recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(),
                        plan.toolArguments(), Map.of("valid", false, "errors", ex.getValidationErrors()),
                        "FAILED", 0, System.currentTimeMillis() - valStart, ex.getMessage());
                failRun(run, "TOOL_VALIDATION_ERROR", ex.getMessage(), runStart);
                throw ex;
            }

            if (checkInterrupt(run, interruptFlag)) {
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        primaryTool.name().equals("rag_search") ? AgentRunState.RETRIEVING : AgentRunState.TOOL_EXECUTING,
                        plan, mode, topK, false, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 3. SENSITIVE TOOL -> HUMAN-IN-THE-LOOP APPROVAL GATE!
            if (primaryTool.sensitive()) {
                return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, runStart, cb);
            }

            ToolContext toolContext = new ToolContext(principal, conversation.getId(), run.getId(), mode, topK, requestedWorkspaceId);

            // 4. RETRIEVING or TOOL_EXECUTING
            if ("rag_search".equals(primaryTool.name())) {
                RagStepResult ragRes = executeRagStep(run, primaryTool, toolContext, plan.toolArguments(), stepCounter, cb);
                retrievedChunks = ragRes.chunks();
                citations = ragRes.citations();
                grounded = ragRes.grounded();
                cb.onCitations(run.getId(), grounded, citations);
            } else {
                // Execute deterministic/catalog tool first
                ToolExecOutcome toolOutcome = executeToolWithTimeoutAndRetry(
                        run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, cb);
                toolOutputSummary = toolOutcome.result().summaryText();
                grounded = true;

                // Optionally also fetch RAG policy citations for grounding
                if (plan.alsoRunRagSearch()) {
                    AgentTool ragTool = toolRegistry.getRequired("rag_search");
                    Map<String, Object> ragArgs = Map.of("query", userMessage, "mode", mode.name(), "topK", topK);
                    argumentValidator.validate(ragTool, ragArgs);
                    ToolExecutionResult ragResult = runToolWithTimeoutAndRetry(ragTool, toolContext, ragArgs).result();
                    retrievedChunks = extractRetrievedChunks(ragResult.data());
                    citations = extractCitations(ragResult.data());
                    cb.onCitations(run.getId(), true, citations);
                }
            }

            if (checkInterrupt(run, interruptFlag)) {
                return handleInterruption(run, stepCounter, new AgentCheckpoint(
                        AgentRunState.SYNTHESIZING, plan, mode, topK, grounded, retrievedChunks, citations, toolOutputSummary, stepCounter.get()),
                        runStart, cb);
            }

            // 5. SYNTHESIZING -> COMPLETED
            return synthesizeAndComplete(
                    principal, conversation, run, userMessage, retrievedChunks, citations, grounded,
                    toolOutputSummary, stepCounter, runStart, streaming, cb);

        } catch (ApiException ex) {
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                failRun(run, ex.getCode(), ex.getMessage(), runStart);
            }
            throw ex;
        } catch (Exception ex) {
            log.error("Agent run {} failed unexpectedly: {}", run.getId(), ex.getMessage(), ex);
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                failRun(run, "INTERNAL_ERROR", ex.getMessage(), runStart);
            }
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_ERROR", "Agent execution failed: " + ex.getMessage(), null, ex);
        } finally {
            activeInterruptFlags.remove(run.getId());
        }
    }

    /**
     * Cooperative interruption: flags an active or pausable run for interruption and persists checkpoint state.
     */
    public AgentRunDetail interruptRun(UserPrincipal principal, UUID runId) {
        AgentRun run = findAccessibleRun(principal, runId);
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            throw DomainExceptions.forbidden("You can only interrupt your own agent runs");
        }
        if (run.getState() == AgentRunState.COMPLETED || run.getState() == AgentRunState.FAILED) {
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Cannot interrupt an agent run in terminal state " + run.getState());
        }

        run.setInterruptRequested(true);
        AtomicBoolean flag = activeInterruptFlags.get(runId);
        if (flag != null) {
            flag.set(true);
        }

        if (run.getState() != AgentRunState.INTERRUPTED && stateMachine.isTransitionAllowed(run.getState(), AgentRunState.INTERRUPTED)) {
            AgentRunState resumeTarget = resolveResumeTarget(run.getState());
            AgentPlan existingPlan = run.getPlanJson() != null
                    ? jsonUtils.fromJson(run.getPlanJson(), AgentPlan.class)
                    : planner.plan(run.getQueryText(), RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK());
            int currentSteps = stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId);
            if (run.getCheckpointJson() == null || run.getCheckpointJson().isBlank()) {
                AgentCheckpoint cp = new AgentCheckpoint(
                        resumeTarget, existingPlan, RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK(),
                        run.isGrounded(), List.of(), parseCitations(run.getCitationsJson()), null, currentSteps);
                run.setCheckpointJson(jsonUtils.toJson(cp));
            }
            AgentRunState from = stateMachine.transition(run, AgentRunState.INTERRUPTED, "interrupted_by_user");
            agentRunRepository.save(run);
            recordTrace(run, currentSteps + 1, from, AgentRunState.INTERRUPTED,
                    "cooperative_interrupt", null, Map.of("requestedBy", principal.email()),
                    Map.of("resumeTargetState", resumeTarget.name()), "INTERRUPTED", 0, 0L, null);
        } else {
            agentRunRepository.save(run);
        }

        return toRunDetail(run);
    }

    /**
     * Checkpoint recovery: resumes an INTERRUPTED run from its saved checkpoint state
     * without repeating already completed steps.
     */
    public ChatAskResponse resumeRun(UserPrincipal principal, UUID runId) {
        AgentRun run = findAccessibleRun(principal, runId);
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            throw DomainExceptions.forbidden("You can only resume your own agent runs");
        }
        if (run.getState() != AgentRunState.INTERRUPTED) {
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Only INTERRUPTED runs can be resumed; current state is " + run.getState());
        }

        Conversation conversation = conversationRepository.findByIdAndWorkspaceId(run.getConversationId(), run.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Conversation not found"));

        long start = System.currentTimeMillis();
        AgentCheckpoint checkpoint = run.getCheckpointJson() != null
                ? jsonUtils.fromJson(run.getCheckpointJson(), AgentCheckpoint.class)
                : new AgentCheckpoint(AgentRunState.PLANNING,
                        planner.plan(run.getQueryText(), RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK()),
                        RetrievalMode.HYBRID, appProperties.getRag().getDefaultTopK(),
                        false, List.of(), List.of(), null,
                        stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId));

        run.setInterruptRequested(false);
        AtomicInteger stepCounter = new AtomicInteger(
                stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), runId));

        AgentPlan plan = checkpoint.plan() != null
                ? checkpoint.plan()
                : planner.plan(run.getQueryText(), checkpoint.retrievalMode(), checkpoint.topK());
        RetrievalMode mode = checkpoint.retrievalMode() != null ? checkpoint.retrievalMode() : RetrievalMode.HYBRID;
        int topK = checkpoint.topK() > 0 ? checkpoint.topK() : appProperties.getRag().getDefaultTopK();

        List<RetrievedChunkDto> retrievedChunks = checkpoint.retrievedChunks() != null
                ? new ArrayList<>(checkpoint.retrievedChunks()) : new ArrayList<>();
        List<CitationDto> citations = checkpoint.citations() != null
                ? new ArrayList<>(checkpoint.citations()) : new ArrayList<>();
        boolean grounded = checkpoint.grounded();
        String toolOutputSummary = checkpoint.toolOutputSummary();

        ToolContext toolContext = new ToolContext(principal, conversation.getId(), run.getId(), mode, topK);

        try {
            AgentRunState target = checkpoint.resumeTargetState() != null
                    ? checkpoint.resumeTargetState() : AgentRunState.SYNTHESIZING;
            AgentTool primaryTool = toolRegistry.getRequired(plan.primaryTool());

            // Defense-in-depth: NEVER allow /resume to bypass the Human Approval Gate for sensitive tools!
            if (primaryTool.sensitive()) {
                Optional<ApprovalRequest> existingApproval = approvalRequestRepository
                        .findByWorkspaceIdAndAgentRunId(principal.workspaceId(), run.getId());
                if (existingApproval.isPresent() && existingApproval.get().getStatus() == ApprovalStatus.REJECTED) {
                    AgentRunState fromInt = transitionAndSave(run, AgentRunState.SYNTHESIZING, "resume_rejected_approval", AgentEventListener.NO_OP, "审批已驳回");
                    String rejectedAnswer = "管理员已拒绝执行敏感操作 `" + primaryTool.name() + "`，无法通过恢复绕过审批。";
                    recordTrace(run, stepCounter.incrementAndGet(), fromInt, AgentRunState.SYNTHESIZING,
                            "approval_gate_enforced", primaryTool.name(), Map.of("status", "REJECTED"),
                            Map.of("blocked", true), "SUCCEEDED", 0, 1L, null);
                    AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "已关闭");
                    run.setFinalAnswer(rejectedAnswer);
                    run.setGrounded(true);
                    agentRunRepository.save(run);
                    recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                            "complete_run", null, null, Map.of("approved", false), "SUCCEEDED", 0, 1L, null);
                    Message msg = persistAssistantMessage(principal.workspaceId(), conversation, run.getId(), rejectedAnswer, true, List.of());
                    return buildChatAskResponse(run, msg.getId(), List.of(), toApprovalDto(existingApproval.get()));
                }
                if (existingApproval.isEmpty() || existingApproval.get().getStatus() != ApprovalStatus.APPROVED) {
                    AgentRunState fromInt = transitionAndSave(run, AgentRunState.PLANNING, "resume_planning", AgentEventListener.NO_OP, "恢复规划...");
                    recordTrace(run, stepCounter.incrementAndGet(), fromInt, AgentRunState.PLANNING,
                            "resume_from_checkpoint", primaryTool.name(), Map.of("resumedFrom", "INTERRUPTED"),
                            Map.of("approvalRequired", true), "SUCCEEDED", 0, 1L, null);
                    AgentRunState fromPlan = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", AgentEventListener.NO_OP, "校验敏感工具参数...");
                    argumentValidator.validate(primaryTool, plan.toolArguments());
                    recordTrace(run, stepCounter.incrementAndGet(), fromPlan, AgentRunState.TOOL_VALIDATION,
                            "validate_tool_arguments", primaryTool.name(), plan.toolArguments(),
                            Map.of("valid", true, "sensitive", true), "SUCCEEDED", 0, 1L, null);
                    return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, start, AgentEventListener.NO_OP);
                }
            }

            if (target == AgentRunState.PLANNING) {
                AgentRunState from = transitionAndSave(run, AgentRunState.PLANNING, "resume_planning", AgentEventListener.NO_OP, "恢复规划...");
                recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.PLANNING,
                        "resume_from_checkpoint", null, Map.of("resumedFrom", "INTERRUPTED"),
                        Map.of("primaryTool", plan.primaryTool()), "SUCCEEDED", 0, 1L, null);

                AgentRunState fromP = transitionAndSave(run, AgentRunState.TOOL_VALIDATION, "validate_tool_arguments", AgentEventListener.NO_OP, "校验工具参数...");
                argumentValidator.validate(primaryTool, plan.toolArguments());
                recordTrace(run, stepCounter.incrementAndGet(), fromP, AgentRunState.TOOL_VALIDATION,
                        "validate_tool_arguments", primaryTool.name(), plan.toolArguments(), Map.of("valid", true), "SUCCEEDED", 0, 1L, null);

                if (primaryTool.sensitive()) {
                    return enterApprovalGate(principal, conversation, run, primaryTool, plan, stepCounter, start, AgentEventListener.NO_OP);
                }
                if ("rag_search".equals(primaryTool.name())) {
                    RagStepResult ragRes = executeRagStep(run, primaryTool, toolContext, plan.toolArguments(), stepCounter, AgentEventListener.NO_OP);
                    retrievedChunks = ragRes.chunks();
                    citations = ragRes.citations();
                    grounded = ragRes.grounded();
                } else {
                    ToolExecOutcome out = executeToolWithTimeoutAndRetry(
                            run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);
                    toolOutputSummary = out.result().summaryText();
                    grounded = true;
                }
            } else if (target == AgentRunState.RETRIEVING) {
                AgentTool ragTool = toolRegistry.getRequired("rag_search");
                Map<String, Object> ragArgs = "rag_search".equals(plan.primaryTool())
                        ? plan.toolArguments()
                        : Map.of("query", run.getQueryText(), "mode", mode.name(), "topK", topK);
                RagStepResult ragRes = executeRagStep(run, ragTool, toolContext, ragArgs, stepCounter, AgentEventListener.NO_OP);
                retrievedChunks = ragRes.chunks();
                citations = ragRes.citations();
                grounded = ragRes.grounded();
            } else if (target == AgentRunState.TOOL_EXECUTING) {
                ToolExecOutcome out = executeToolWithTimeoutAndRetry(
                        run, primaryTool, toolContext, plan.toolArguments(), AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);
                toolOutputSummary = out.result().summaryText();
                grounded = true;
            }

            // Now synthesize and complete from checkpoint!
            return synthesizeAndComplete(
                    principal, conversation, run, run.getQueryText(), retrievedChunks, citations,
                    grounded, toolOutputSummary, stepCounter, start, false, AgentEventListener.NO_OP);
        } catch (ApiException ex) {
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                failRun(run, ex.getCode(), ex.getMessage(), start);
            }
            throw ex;
        } catch (Exception ex) {
            if (run.getState() != AgentRunState.FAILED && run.getState() != AgentRunState.COMPLETED) {
                failRun(run, "INTERNAL_ERROR", ex.getMessage(), start);
            }
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "INTERNAL_ERROR", "Failed to resume agent run: " + ex.getMessage(), null, ex);
        }
    }

    /**
     * Human-in-the-loop ADMIN approval decision (strictly idempotent).
     */
    public ApprovalDecisionResponse decideApproval(UserPrincipal principal, UUID approvalId, ApprovalDecisionRequest req) {
        accessControl.requireAdmin(principal);
        ApprovalRequest approval = principal.isGlobalAdmin()
                ? approvalRequestRepository.findById(approvalId)
                        .orElseThrow(() -> DomainExceptions.notFound("Approval request not found"))
                : approvalRequestRepository.findByIdAndWorkspaceId(approvalId, principal.workspaceId())
                        .orElseThrow(() -> DomainExceptions.notFound("Approval request not found"));
        AgentRun run = agentRunRepository.findByIdAndWorkspaceId(approval.getAgentRunId(), approval.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Associated agent run not found"));

        // Idempotent: if already decided, return existing decision without re-executing side effects!
        if (approval.getStatus() != ApprovalStatus.PENDING) {
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), run.getFinalAnswer());
        }

        if (run.getState() != AgentRunState.AWAITING_APPROVAL) {
            throw DomainExceptions.conflict("INVALID_STATE_TRANSITION",
                    "Agent run is not awaiting approval; current state is " + run.getState());
        }

        long start = System.currentTimeMillis();
        AtomicInteger stepCounter = new AtomicInteger(
                stepTraceRepository.countByWorkspaceIdAndAgentRunId(approval.getWorkspaceId(), run.getId()));

        approval.setDecidedBy(principal.userId());
        approval.setDecisionComment(req.comment());
        approval.setDecidedAt(Instant.now());

        Conversation conversation = conversationRepository.findByIdAndWorkspaceId(run.getConversationId(), approval.getWorkspaceId())
                .orElse(null);

        if (Boolean.TRUE.equals(req.approved())) {
            approval.setStatus(ApprovalStatus.APPROVED);
            approval = approvalRequestRepository.save(approval);

            AgentTool tool = toolRegistry.getRequired(approval.getToolName());
            Map<String, Object> args = jsonUtils.fromJson(approval.getToolArgumentsJson(), new TypeReference<>() {});
            argumentValidator.validate(tool, args);

            ToolContext toolContext = new ToolContext(principal, run.getConversationId(), run.getId(), RetrievalMode.HYBRID, 5, approval.getWorkspaceId());
            ToolExecOutcome execOutcome = executeToolWithTimeoutAndRetry(
                    run, tool, toolContext, args, AgentRunState.TOOL_EXECUTING, stepCounter, AgentEventListener.NO_OP);

            approval.setResultJson(jsonUtils.toJson(execOutcome.result().data()));
            approval = approvalRequestRepository.save(approval);

            AgentRunState fromExec = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_approved_action", AgentEventListener.NO_OP, "汇总审批执行结果...");
            String answer = execOutcome.result().summaryText()
                    + (req.comment() != null && !req.comment().isBlank() ? "\n\n> **审批备注**：" + req.comment() : "");
            recordTrace(run, stepCounter.incrementAndGet(), fromExec, AgentRunState.SYNTHESIZING,
                    "synthesize_approved_action", tool.name(), Map.of("approved", true),
                    Map.of("answerLength", answer.length()), "SUCCEEDED", 0, System.currentTimeMillis() - start, null);

            AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "执行完成");
            run.setFinalAnswer(answer);
            run.setGrounded(true);
            run.setTotalLatencyMs(run.getTotalLatencyMs() + (System.currentTimeMillis() - start));
            agentRunRepository.save(run);
            recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                    "complete_run", null, null, Map.of("state", "COMPLETED"), "SUCCEEDED", 0, 1L, null);

            persistAssistantMessage(approval.getWorkspaceId(), conversation, run.getId(), answer, true, List.of());
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), answer);
        } else {
            approval.setStatus(ApprovalStatus.REJECTED);
            approval.setResultJson(jsonUtils.toJson(Map.of("status", "REJECTED", "reason", req.comment() == null ? "" : req.comment())));
            approval = approvalRequestRepository.save(approval);

            AgentRunState fromWait = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_rejected_action", AgentEventListener.NO_OP, "生成审批驳回说明...");
            String answer = "管理员已拒绝执行敏感操作 `" + approval.getToolName() + "`（" + approval.getActionSummary() + "），该操作未生效。"
                    + (req.comment() != null && !req.comment().isBlank() ? "\n\n> **驳回原因**：" + req.comment() : "");
            recordTrace(run, stepCounter.incrementAndGet(), fromWait, AgentRunState.SYNTHESIZING,
                    "synthesize_rejected_action", approval.getToolName(), Map.of("approved", false),
                    Map.of("status", "REJECTED"), "SUCCEEDED", 0, System.currentTimeMillis() - start, null);

            AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", AgentEventListener.NO_OP, "已关闭");
            run.setFinalAnswer(answer);
            run.setGrounded(true);
            run.setTotalLatencyMs(run.getTotalLatencyMs() + (System.currentTimeMillis() - start));
            agentRunRepository.save(run);
            recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                    "complete_run", null, null, Map.of("state", "COMPLETED", "approved", false), "SUCCEEDED", 0, 1L, null);

            persistAssistantMessage(approval.getWorkspaceId(), conversation, run.getId(), answer, true, List.of());
            return new ApprovalDecisionResponse(toApprovalDto(approval), toRunDetail(run), answer);
        }
    }

    public List<AgentRunSummary> listRuns(UserPrincipal principal, int limit) {
        int safeLimit = Math.max(1, Math.min(100, limit));
        List<AgentRun> runs;
        Map<UUID, String> emailById;
        if (principal.isGlobalAdmin()) {
            runs = agentRunRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, safeLimit));
            emailById = userRepository.findAllByOrderByCreatedAtAsc()
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        } else {
            runs = principal.isAdmin()
                    ? agentRunRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId(), PageRequest.of(0, safeLimit))
                    : agentRunRepository.findByWorkspaceIdAndUserIdOrderByCreatedAtDesc(principal.workspaceId(), principal.userId(), PageRequest.of(0, safeLimit));
            emailById = userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId())
                    .stream().collect(Collectors.toMap(User::getId, User::getEmail, (a, b) -> a));
        }

        return runs.stream()
                .map(r -> new AgentRunSummary(
                        r.getId(), r.getConversationId(), r.getUserId(),
                        emailById.getOrDefault(r.getUserId(), ""),
                        r.getQueryText(), r.getState(), r.getCurrentStep(),
                        r.isGrounded(), r.getTotalLatencyMs(), r.getCreatedAt(), r.getUpdatedAt()
                ))
                .toList();
    }

    public AgentRunDetail getRunDetail(UserPrincipal principal, UUID runId) {
        AgentRun run = findAccessibleRun(principal, runId);
        if (!principal.isAdmin() && !run.getUserId().equals(principal.userId())) {
            throw DomainExceptions.forbidden("Access denied to another user's agent run");
        }
        return toRunDetail(run);
    }

    public List<ApprovalRequestDto> listApprovals(UserPrincipal principal, ApprovalStatus status) {
        List<ApprovalRequest> list;
        if (principal.isGlobalAdmin()) {
            list = status != null
                    ? approvalRequestRepository.findByStatusOrderByCreatedAtDesc(status)
                    : approvalRequestRepository.findAllByOrderByCreatedAtDesc();
        } else if (principal.isAdmin()) {
            list = status != null
                    ? approvalRequestRepository.findByWorkspaceIdAndStatusOrderByCreatedAtDesc(principal.workspaceId(), status)
                    : approvalRequestRepository.findByWorkspaceIdOrderByCreatedAtDesc(principal.workspaceId());
        } else {
            list = status != null
                    ? approvalRequestRepository.findByWorkspaceIdAndRequestedByAndStatusOrderByCreatedAtDesc(
                            principal.workspaceId(), principal.userId(), status)
                    : approvalRequestRepository.findByWorkspaceIdAndRequestedByOrderByCreatedAtDesc(
                            principal.workspaceId(), principal.userId());
        }
        return list.stream().map(this::toApprovalDto).toList();
    }

    private AgentRun findAccessibleRun(UserPrincipal principal, UUID runId) {
        if (principal.isGlobalAdmin()) {
            return agentRunRepository.findById(runId)
                    .orElseThrow(() -> DomainExceptions.notFound("Agent run not found"));
        }
        return agentRunRepository.findByIdAndWorkspaceId(runId, principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Agent run not found"));
    }

    public ToolExecutionResult executeToolWithTimeoutAndRetryDirect(AgentTool tool,
                                                                    ToolContext context,
                                                                    Map<String, Object> arguments,
                                                                    int timeoutSeconds,
                                                                    int maxRetries) {
        argumentValidator.validate(tool, arguments);
        return invokeToolWithTimeoutAndRetry(tool, context, arguments, timeoutSeconds, maxRetries).result();
    }

    private ChatAskResponse enterApprovalGate(UserPrincipal principal,
                                              Conversation conversation,
                                              AgentRun run,
                                              AgentTool tool,
                                              AgentPlan plan,
                                              AtomicInteger stepCounter,
                                              long runStart,
                                              AgentEventListener cb) {
        long start = System.currentTimeMillis();
        AgentRunState from = transitionAndSave(run, AgentRunState.AWAITING_APPROVAL, "awaiting_admin_approval", cb,
                "敏感操作需要管理员人工审批...");

        String title = String.valueOf(plan.toolArguments().getOrDefault("title", "企业制度通知"));
        String audience = String.valueOf(plan.toolArguments().getOrDefault("audience", "ALL_EMPLOYEES"));

        ApprovalRequest approval = approvalRequestRepository
                .findByWorkspaceIdAndAgentRunId(principal.workspaceId(), run.getId())
                .orElseGet(() -> {
                    ApprovalRequest created = new ApprovalRequest();
                    created.setWorkspaceId(principal.workspaceId());
                    created.setAgentRunId(run.getId());
                    created.setRequestedBy(principal.userId());
                    created.setToolName(tool.name());
                    created.setActionSummary("向 " + audience + " 发布《" + title + "》");
                    created.setToolArgumentsJson(jsonUtils.toJson(plan.toolArguments()));
                    created.setStatus(ApprovalStatus.PENDING);
                    return approvalRequestRepository.save(created);
                });

        String pendingAnswer = "该操作属于敏感对外发布动作（`" + tool.name() + "`），已暂停并提交管理员人工审批。\n\n"
                + "- **审批单号**：`" + approval.getId() + "`\n"
                + "- **操作摘要**：" + approval.getActionSummary() + "\n"
                + "- **当前状态**：`AWAITING_APPROVAL`（待管理员批准后自动执行）";

        run.setFinalAnswer(pendingAnswer);
        run.setGrounded(true);
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        agentRunRepository.save(run);

        recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.AWAITING_APPROVAL,
                "request_human_approval", tool.name(), plan.toolArguments(),
                Map.of("approvalId", approval.getId().toString(), "status", "PENDING"),
                "WAITING_APPROVAL", 0, System.currentTimeMillis() - start, null);

        Message msg = persistAssistantMessage(principal.workspaceId(), conversation, run.getId(), pendingAnswer, true, List.of());
        ApprovalRequestDto approvalDto = toApprovalDto(approval);
        cb.onApprovalRequired(run.getId(), approvalDto);

        return buildChatAskResponse(run, msg.getId(), List.of(), approvalDto);
    }

    private ChatAskResponse handleInterruption(AgentRun run,
                                               AtomicInteger stepCounter,
                                               AgentCheckpoint checkpoint,
                                               long runStart,
                                               AgentEventListener cb) {
        AgentRunState from = transitionAndSave(run, AgentRunState.INTERRUPTED, "interrupted_checkpoint_saved", cb,
                "任务已协作中断并保存检查点");
        run.setCheckpointJson(jsonUtils.toJson(checkpoint));
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        agentRunRepository.save(run);

        recordTrace(run, stepCounter.incrementAndGet(), from, AgentRunState.INTERRUPTED,
                "checkpoint_interrupt", null, null,
                Map.of("resumeTargetState", checkpoint.resumeTargetState().name()),
                "INTERRUPTED", 0, 1L, null);

        return buildChatAskResponse(run, null, checkpoint.citations(), null);
    }

    private record RagStepResult(List<RetrievedChunkDto> chunks, List<CitationDto> citations, boolean grounded) {}

    private RagStepResult executeRagStep(AgentRun run,
                                         AgentTool ragTool,
                                         ToolContext toolContext,
                                         Map<String, Object> args,
                                         AtomicInteger stepCounter,
                                         AgentEventListener cb) {
        ToolExecOutcome outcome = executeToolWithTimeoutAndRetry(
                run, ragTool, toolContext, args, AgentRunState.RETRIEVING, stepCounter, cb);
        List<RetrievedChunkDto> chunks = extractRetrievedChunks(outcome.result().data());
        List<CitationDto> citations = extractCitations(outcome.result().data());
        boolean grounded = Boolean.TRUE.equals(outcome.result().data().get("grounded"));
        return new RagStepResult(chunks, citations, grounded);
    }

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
        long synthStart = System.currentTimeMillis();
        AgentRunState fromBeforeSynth = transitionAndSave(run, AgentRunState.SYNTHESIZING, "synthesize_answer", cb,
                "正在基于已授权知识库证据生成带引用回答...");

        List<AiMessage> history = loadRecentHistory(principal.workspaceId(), conversation.getId(), userMessage);
        List<AiMessage> promptMessages = promptBuilder.buildGroundedMessages(
                userMessage, grounded ? retrievedChunks : List.of(), toolOutputSummary, history);

        AiChatResponse aiResponse;
        boolean hasEvidence = grounded || (toolOutputSummary != null && !toolOutputSummary.isBlank());
        if (!hasEvidence) {
            // Strict anti-hallucination refusal without invoking LLM hallucination risk when zero grounded chunks exist
            String refusal = LocalTestAiClient.REFUSAL_MESSAGE;
            if (streaming) {
                for (int i = 0; i < refusal.length(); i += 10) {
                    cb.onToken(run.getId(), refusal.substring(i, Math.min(refusal.length(), i + 10)));
                }
            }
            aiResponse = new AiChatResponse(refusal, aiModelClient.providerName(), aiModelClient.chatModelName(),
                    TokenUsage.zero(), 1L);
        } else {
            AiChatRequest aiReq = new AiChatRequest(promptMessages, true, userMessage);
            aiResponse = streaming
                    ? aiModelClient.streamChat(aiReq, delta -> cb.onToken(run.getId(), delta))
                    : aiModelClient.chat(aiReq);
            aiUsageService.recordUsage(
                    principal.workspaceId(), principal.userId(), run.getId(),
                    streaming ? "CHAT_STREAM" : "CHAT_ASK",
                    aiResponse.provider(), aiResponse.model(),
                    aiResponse.usage(), aiResponse.latencyMs(), true, null);
        }

        String finalAnswer = aiResponse.content();
        boolean finalGrounded = hasEvidence && !isFullRefusalAnswer(finalAnswer);
        List<CitationDto> finalCitations = finalGrounded ? citations : List.of();

        recordTrace(run, stepCounter.incrementAndGet(), fromBeforeSynth, AgentRunState.SYNTHESIZING,
                "synthesize_answer", null,
                Map.of("groundedEvidence", hasEvidence, "citationCount", finalCitations.size(), "streaming", streaming),
                Map.of("provider", aiResponse.provider(), "model", aiResponse.model(),
                        "totalTokens", aiResponse.usage().totalTokens()),
                "SUCCEEDED", 0, System.currentTimeMillis() - synthStart, null);

        AgentRunState fromSynth = transitionAndSave(run, AgentRunState.COMPLETED, "completed", cb, "回答生成完成");
        run.setFinalAnswer(finalAnswer);
        run.setGrounded(finalGrounded);
        run.setCitationsJson(jsonUtils.toJson(finalCitations));
        run.setPromptTokens(run.getPromptTokens() + aiResponse.usage().promptTokens());
        run.setCompletionTokens(run.getCompletionTokens() + aiResponse.usage().completionTokens());
        run.setEstimatedCostUsd(run.getEstimatedCostUsd().add(aiResponse.usage().estimatedCostUsd()));
        run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
        agentRunRepository.save(run);

        recordTrace(run, stepCounter.incrementAndGet(), fromSynth, AgentRunState.COMPLETED,
                "complete_run", null, null,
                Map.of("grounded", finalGrounded, "latencyMs", run.getTotalLatencyMs()),
                "SUCCEEDED", 0, 1L, null);

        Message assistantMsg = persistAssistantMessage(
                principal.workspaceId(), conversation, run.getId(), finalAnswer, finalGrounded, finalCitations);

        return buildChatAskResponse(run, assistantMsg.getId(), finalCitations, null);
    }

    private record ToolExecOutcome(ToolExecutionResult result, int retryCount, long latencyMs) {}

    private ToolExecOutcome executeToolWithTimeoutAndRetry(AgentRun run,
                                                           AgentTool tool,
                                                           ToolContext context,
                                                           Map<String, Object> arguments,
                                                           AgentRunState targetState,
                                                           AtomicInteger stepCounter,
                                                           AgentEventListener cb) {
        String stepMsg = targetState == AgentRunState.RETRIEVING
                ? "正在执行混合知识库检索 (Hybrid RAG)..."
                : "正在执行工具: " + tool.name() + "...";
        AgentRunState from = transitionAndSave(run, targetState, "execute_" + tool.name(), cb, stepMsg);
        long start = System.currentTimeMillis();
        try {
            ToolExecOutcome outcome = runToolWithTimeoutAndRetry(tool, context, arguments);
            recordTrace(run, stepCounter.incrementAndGet(), from, targetState,
                    "execute_" + tool.name(), tool.name(), arguments,
                    Map.of("success", outcome.result().success(), "summary", outcome.result().summaryText()),
                    "SUCCEEDED", outcome.retryCount(), outcome.latencyMs(), null);
            return outcome;
        } catch (Exception ex) {
            long elapsed = System.currentTimeMillis() - start;
            recordTrace(run, stepCounter.incrementAndGet(), from, targetState,
                    "execute_" + tool.name(), tool.name(), arguments, null,
                    "FAILED", appProperties.getAgent().getToolMaxRetries(), elapsed, ex.getMessage());
            throw ex;
        }
    }

    private ToolExecOutcome runToolWithTimeoutAndRetry(AgentTool tool, ToolContext context, Map<String, Object> arguments) {
        return invokeToolWithTimeoutAndRetry(
                tool, context, arguments,
                appProperties.getAgent().getToolTimeoutSeconds(),
                appProperties.getAgent().getToolMaxRetries()
        );
    }

    private ToolExecOutcome invokeToolWithTimeoutAndRetry(AgentTool tool,
                                                          ToolContext context,
                                                          Map<String, Object> arguments,
                                                          int timeoutSeconds,
                                                          int maxRetries) {
        long start = System.currentTimeMillis();
        int maxAttempts = Math.max(1, maxRetries + 1);
        Exception lastError = null;
        int retries = 0;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            Future<ToolExecutionResult> future = toolExecutor.submit(() -> tool.execute(context, arguments));
            try {
                ToolExecutionResult result = future.get(Math.max(1, timeoutSeconds), TimeUnit.SECONDS);
                return new ToolExecOutcome(result, retries, System.currentTimeMillis() - start);
            } catch (TimeoutException te) {
                future.cancel(true);
                lastError = te;
                if (attempt < maxAttempts) {
                    retries++;
                    log.warn("Tool '{}' timed out after {}s (attempt {}/{}); retrying", tool.name(), timeoutSeconds, attempt, maxAttempts);
                    sleepQuietly(50L * attempt);
                } else {
                    throw new ApiException(org.springframework.http.HttpStatus.GATEWAY_TIMEOUT,
                            "TOOL_TIMEOUT", "Tool '" + tool.name() + "' timed out after " + timeoutSeconds + "s", null, te);
                }
            } catch (ExecutionException ee) {
                Throwable cause = ee.getCause();
                if (cause instanceof ApiException apiEx && apiEx.getStatus().is4xxClientError()) {
                    throw apiEx;
                }
                lastError = (cause instanceof Exception e) ? e : new RuntimeException(cause);
                if (attempt < maxAttempts) {
                    retries++;
                    log.warn("Tool '{}' failed on attempt {}/{}: {}; retrying", tool.name(), attempt, maxAttempts, lastError.getMessage());
                    sleepQuietly(50L * attempt);
                } else {
                    if (cause instanceof ApiException apiEx) {
                        throw apiEx;
                    }
                    throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                            "TOOL_EXECUTION_FAILED", "Tool '" + tool.name() + "' failed after retries: " + lastError.getMessage(), null, lastError);
                }
            } catch (InterruptedException ie) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "TOOL_INTERRUPTED", "Tool execution interrupted", null, ie);
            }
        }
        throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                "TOOL_EXECUTION_FAILED", "Tool execution failed", null, lastError);
    }

    private AgentRunState transitionAndSave(AgentRun run, AgentRunState target, String stepName,
                                            AgentEventListener cb, String statusMessage) {
        AgentRunState from = stateMachine.transition(run, target, stepName);
        agentRunRepository.save(run);
        cb.onStatus(run.getId(), run.getConversationId(), target, stepName, statusMessage);
        return from;
    }

    private void failRun(AgentRun run, String errorCode, String errorMessage, long runStart) {
        if (stateMachine.isTransitionAllowed(run.getState(), AgentRunState.FAILED)) {
            AgentRunState from = stateMachine.transition(run, AgentRunState.FAILED, "failed");
            run.setErrorCode(errorCode);
            run.setErrorMessage(errorMessage);
            run.setTotalLatencyMs(System.currentTimeMillis() - runStart);
            agentRunRepository.save(run);
            int order = stepTraceRepository.countByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), run.getId()) + 1;
            recordTrace(run, order, from, AgentRunState.FAILED, "run_failed", null, null,
                    Map.of("errorCode", errorCode == null ? "ERROR" : errorCode), "FAILED", 0, 0L, errorMessage);
        }
    }

    private boolean checkInterrupt(AgentRun run, AtomicBoolean localFlag) {
        if (localFlag.get()) {
            return true;
        }
        return agentRunRepository.findByIdAndWorkspaceId(run.getId(), run.getWorkspaceId())
                .map(AgentRun::isInterruptRequested)
                .orElse(false);
    }

    private AgentRunState resolveResumeTarget(AgentRunState currentState) {
        return switch (currentState) {
            case CREATED, PLANNING, AWAITING_APPROVAL -> AgentRunState.PLANNING;
            case TOOL_VALIDATION, RETRIEVING -> AgentRunState.RETRIEVING;
            case TOOL_EXECUTING -> AgentRunState.TOOL_EXECUTING;
            default -> AgentRunState.SYNTHESIZING;
        };
    }

    private List<AiMessage> loadRecentHistory(UUID workspaceId, UUID conversationId, String currentMessage) {
        List<Message> all = messageRepository.findByWorkspaceIdAndConversationIdOrderByCreatedAtAsc(workspaceId, conversationId);
        int maxHistory = Math.max(0, appProperties.getAgent().getMaxHistoryMessages());
        if (all.isEmpty() || maxHistory == 0) {
            return List.of();
        }
        // Exclude the latest user message we are currently answering
        int end = all.size();
        if (end > 0 && all.get(end - 1).getRole() == MessageRole.USER
                && Objects.equals(all.get(end - 1).getContent(), currentMessage)) {
            end--;
        }
        int start = Math.max(0, end - maxHistory);
        List<AiMessage> history = new ArrayList<>();
        for (int i = start; i < end; i++) {
            Message m = all.get(i);
            history.add(new AiMessage(m.getRole() == MessageRole.USER ? "user" : "assistant", m.getContent()));
        }
        return history;
    }

    private Message persistAssistantMessage(UUID workspaceId, Conversation conversation, UUID runId,
                                            String content, boolean grounded, List<CitationDto> citations) {
        Message msg = new Message();
        msg.setWorkspaceId(workspaceId);
        msg.setConversationId(conversation != null ? conversation.getId() : null);
        msg.setRole(MessageRole.ASSISTANT);
        msg.setContent(content);
        msg.setGrounded(grounded);
        msg.setCitationsJson(jsonUtils.toJson(citations));
        msg.setAgentRunId(runId);
        msg.setTokenCount(aiUsageService.estimateTokens(content));
        if (conversation != null) {
            msg = messageRepository.save(msg);
            conversation.setUpdatedAt(Instant.now());
            conversationRepository.save(conversation);
        }
        return msg;
    }

    private void recordTrace(AgentRun run, int order, AgentRunState from, AgentRunState to,
                             String stepName, String toolName, Object input, Object output,
                             String status, int retryCount, long latencyMs, String errorMessage) {
        AgentStepTrace trace = new AgentStepTrace();
        trace.setWorkspaceId(run.getWorkspaceId());
        trace.setAgentRunId(run.getId());
        trace.setStepOrder(order);
        trace.setFromState(from);
        trace.setToState(to);
        trace.setStepName(stepName);
        trace.setToolName(toolName);
        trace.setInputJson(input != null ? jsonUtils.toJson(input) : null);
        trace.setOutputJson(output != null ? jsonUtils.toJson(output) : null);
        trace.setStatus(status);
        trace.setRetryCount(retryCount);
        trace.setLatencyMs(latencyMs);
        trace.setErrorMessage(errorMessage);
        stepTraceRepository.save(trace);
    }

    private ChatAskResponse buildChatAskResponse(AgentRun run, UUID messageId,
                                                 List<CitationDto> citations, ApprovalRequestDto pendingApproval) {
        List<StepTraceDto> traces = loadTraces(run.getWorkspaceId(), run.getId());
        UsageSummaryDto usage = new UsageSummaryDto(
                run.getPromptTokens(), run.getCompletionTokens(),
                run.getPromptTokens() + run.getCompletionTokens(),
                run.getEstimatedCostUsd() != null ? run.getEstimatedCostUsd() : BigDecimal.ZERO
        );
        return new ChatAskResponse(
                run.getConversationId(), messageId, run.getId(), run.getState(),
                run.getFinalAnswer(), run.isGrounded(), citations, pendingApproval, traces, usage, run.getTotalLatencyMs()
        );
    }

    private AgentRunDetail toRunDetail(AgentRun run) {
        List<StepTraceDto> traces = loadTraces(run.getWorkspaceId(), run.getId());
        ApprovalRequestDto approval = approvalRequestRepository
                .findByWorkspaceIdAndAgentRunId(run.getWorkspaceId(), run.getId())
                .map(this::toApprovalDto)
                .orElse(null);
        UsageSummaryDto usage = new UsageSummaryDto(
                run.getPromptTokens(), run.getCompletionTokens(),
                run.getPromptTokens() + run.getCompletionTokens(),
                run.getEstimatedCostUsd() != null ? run.getEstimatedCostUsd() : BigDecimal.ZERO
        );
        return new AgentRunDetail(
                run.getId(), run.getConversationId(), run.getUserId(), run.getQueryText(),
                run.getState(), run.getCurrentStep(), run.isInterruptRequested(), run.getCheckpointJson(),
                run.getFinalAnswer(), run.isGrounded(), run.getErrorMessage(), run.getTotalLatencyMs(),
                traces, approval, usage, run.getCreatedAt(), run.getUpdatedAt()
        );
    }

    private List<StepTraceDto> loadTraces(UUID workspaceId, UUID runId) {
        return stepTraceRepository.findByWorkspaceIdAndAgentRunIdOrderByStepOrderAsc(workspaceId, runId)
                .stream()
                .map(t -> new StepTraceDto(
                        t.getId(), t.getStepOrder(), t.getFromState(), t.getToState(),
                        t.getStepName(), t.getToolName(), t.getInputJson(), t.getOutputJson(),
                        t.getStatus(), t.getLatencyMs(), t.getErrorMessage(), t.getCreatedAt()
                ))
                .toList();
    }

    private ApprovalRequestDto toApprovalDto(ApprovalRequest a) {
        String requesterName = userRepository.findByIdAndWorkspaceId(a.getRequestedBy(), a.getWorkspaceId())
                .map(User::getFullName).orElse("Workspace User");
        String reviewerName = a.getDecidedBy() == null ? null
                : userRepository.findByIdAndWorkspaceId(a.getDecidedBy(), a.getWorkspaceId())
                .map(User::getFullName).orElse("Workspace Admin");
        return new ApprovalRequestDto(
                a.getId(), a.getAgentRunId(), a.getWorkspaceId(),
                a.getRequestedBy(), requesterName,
                a.getToolName(), a.getActionSummary(), a.getToolArgumentsJson(),
                a.getStatus(), a.getDecidedBy(), reviewerName,
                a.getDecisionComment(), a.getResultJson(), a.getCreatedAt(), a.getDecidedAt()
        );
    }

    @SuppressWarnings("unchecked")
    private List<RetrievedChunkDto> extractRetrievedChunks(Map<String, Object> data) {
        Object raw = data.get("results");
        if (raw instanceof List<?> list) {
            return (List<RetrievedChunkDto>) list;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<CitationDto> extractCitations(Map<String, Object> data) {
        Object raw = data.get("citations");
        if (raw instanceof List<?> list) {
            return (List<CitationDto>) list;
        }
        return List.of();
    }

    private List<CitationDto> parseCitations(String json) {
        if (json == null || json.isBlank()) return List.of();
        List<CitationDto> parsed = jsonUtils.fromJson(json, new TypeReference<>() {});
        return parsed != null ? parsed : List.of();
    }

    public static boolean isFullRefusalAnswer(String answer) {
        if (answer == null || answer.isBlank()) {
            return true;
        }
        String trimmed = answer.trim();
        if (trimmed.startsWith("根据现有企业知识库资料，无法确认")) {
            return true;
        }
        boolean hasInlineCitations = CITATION_REF_PATTERN.matcher(trimmed).find();
        return !hasInlineCitations
                && (trimmed.contains("无法确认该问题") || trimmed.contains("根据现有企业知识库资料，无法确认"));
    }

    private void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
