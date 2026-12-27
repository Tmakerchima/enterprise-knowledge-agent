package com.enterprise.knowledge;

import com.enterprise.knowledge.agent.AgentExecutionService;
import com.enterprise.knowledge.agent.AgentStateMachine;
import com.enterprise.knowledge.agent.tool.AgentTool;
import com.enterprise.knowledge.agent.tool.ReimbursementCalculatorTool;
import com.enterprise.knowledge.agent.tool.ToolArgumentValidator;
import com.enterprise.knowledge.common.exception.ApiException;
import com.enterprise.knowledge.common.exception.IllegalStateTransitionException;
import com.enterprise.knowledge.common.exception.ToolValidationException;
import com.enterprise.knowledge.domain.entity.AgentRun;
import com.enterprise.knowledge.domain.entity.Conversation;
import com.enterprise.knowledge.domain.enums.AgentRunState;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.repository.AgentRunRepository;
import com.enterprise.knowledge.repository.ConversationRepository;
import com.enterprise.knowledge.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentEngineeringWorkflowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AgentStateMachine stateMachine;

    @Autowired
    private ToolArgumentValidator argumentValidator;

    @Autowired
    private ReimbursementCalculatorTool calculatorTool;

    @Autowired
    private AgentExecutionService executionService;

    @Autowired
    private AgentRunRepository agentRunRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Test
    void stateMachineEnforcesExplicitTransitionsAndRejectsIllegalOnes() {
        AgentRun run = new AgentRun();
        run.setState(AgentRunState.CREATED);

        // Valid happy path
        stateMachine.transition(run, AgentRunState.PLANNING, "plan");
        stateMachine.transition(run, AgentRunState.TOOL_VALIDATION, "validate");
        stateMachine.transition(run, AgentRunState.RETRIEVING, "retrieve");
        stateMachine.transition(run, AgentRunState.SYNTHESIZING, "synth");
        stateMachine.transition(run, AgentRunState.COMPLETED, "done");
        assertThat(run.getState()).isEqualTo(AgentRunState.COMPLETED);
        assertThat(run.getCompletedAt()).isNotNull();

        // Terminal state cannot transition anywhere
        assertThatThrownBy(() -> stateMachine.transition(run, AgentRunState.PLANNING, "illegal"))
                .isInstanceOf(IllegalStateTransitionException.class)
                .hasMessageContaining("COMPLETED to PLANNING");

        // CREATED cannot jump straight to COMPLETED
        AgentRun fresh = new AgentRun();
        fresh.setState(AgentRunState.CREATED);
        assertThatThrownBy(() -> stateMachine.transition(fresh, AgentRunState.COMPLETED, "skip"))
                .isInstanceOf(IllegalStateTransitionException.class);
    }

    @Test
    void toolSchemaValidatorRejectsInvalidArgumentsBeforeExecution() {
        // Missing required field
        assertThatThrownBy(() -> argumentValidator.validate(calculatorTool, Map.of("cityTier", "TIER_1")))
                .isInstanceOf(ToolValidationException.class)
                .satisfies(ex -> assertThat(((ToolValidationException) ex).getValidationErrors()).containsKey("nights"));

        // Out-of-range integer & invalid enum & unknown parameter
        assertThatThrownBy(() -> argumentValidator.validate(calculatorTool, Map.of(
                "cityTier", "MARS_COLONY",
                "nights", 99,
                "unknownParam", "bad"
        )))
                .isInstanceOf(ToolValidationException.class)
                .satisfies(ex -> {
                    Map<String, String> errs = ((ToolValidationException) ex).getValidationErrors();
                    assertThat(errs).containsKeys("cityTier", "nights", "unknownParam");
                });

        // Valid payload passes
        assertThatCode(() -> argumentValidator.validate(calculatorTool, Map.of(
                "cityTier", "TIER_1", "nights", 3, "days", 3, "roleLevel", "STANDARD"
        ))).doesNotThrowAnyException();
    }

    @Test
    void toolTimeoutAndRetryRecoversTransientFailureAndFailsOnTimeout() {
        UserPrincipal principal = new UserPrincipal(UUID.randomUUID(), UUID.randomUUID(), "t@t.local", "T", UserRole.ADMIN, Department.GENERAL);
        AgentTool.ToolContext ctx = new AgentTool.ToolContext(principal, UUID.randomUUID(), UUID.randomUUID(), RetrievalMode.HYBRID, 5);

        // 1. Transient failure recovers on attempt 2
        AtomicInteger attempts = new AtomicInteger(0);
        AgentTool flakyTool = new AgentTool() {
            @Override public String name() { return "flaky_tool"; }
            @Override public String description() { return "Flaky tool"; }
            @Override public boolean sensitive() { return false; }
            @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "required", List.of(), "properties", Map.of()); }
            @Override public Map<String, Object> outputSchema() { return Map.of("type", "object"); }
            @Override public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
                if (attempts.incrementAndGet() == 1) {
                    throw new RuntimeException("Transient network hiccup");
                }
                return new ToolExecutionResult(true, Map.of("recovered", true), "ok");
            }
        };
        AgentTool.ToolExecutionResult recovered = executionService.executeToolWithTimeoutAndRetryDirect(flakyTool, ctx, Map.of(), 2, 2);
        assertThat(recovered.success()).isTrue();
        assertThat(attempts.get()).isEqualTo(2);

        // 2. Slow tool exceeds timeout and raises TOOL_TIMEOUT
        AgentTool hangingTool = new AgentTool() {
            @Override public String name() { return "slow_tool"; }
            @Override public String description() { return "Slow tool"; }
            @Override public boolean sensitive() { return false; }
            @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "required", List.of(), "properties", Map.of()); }
            @Override public Map<String, Object> outputSchema() { return Map.of("type", "object"); }
            @Override public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new ToolExecutionResult(true, Map.of(), "late");
            }
        };
        assertThatThrownBy(() -> executionService.executeToolWithTimeoutAndRetryDirect(hangingTool, ctx, Map.of(), 1, 0))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("TOOL_TIMEOUT"));
    }

    @Test
    void fullAgentWorkflowIdempotencyApprovalRejectInterruptResumeAndSseStream() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminToken = registerWorkspace("Agent Corp " + suffix, "admin-" + suffix + "@agent.test");
        String memberToken = createAndLoginMember(adminToken, "member-" + suffix + "@agent.test");

        // Upload travel policy doc so calculator + RAG have citations
        MockMultipartFile docFile = new MockMultipartFile("file", "travel.md", "text/markdown",
                "# 差旅管理与报销制度\n## 住宿与餐补\n一线城市（北上广深）住宿650元/晚，餐补120元/天。".getBytes(StandardCharsets.UTF_8));
        MvcResult upRes = mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(docFile).param("accessLevel", "ALL_EMPLOYEES").param("category", "TRAVEL")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted()).andReturn();
        waitUntilReady(adminToken, objectMapper.readTree(upRes.getResponse().getContentAsString()).get("id").asText());

        // 1. Deterministic reimbursement_calculator tool + Idempotency-Key test
        String idemKey = "calc-idem-" + suffix;
        MvcResult calcRes1 = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "帮我计算一线城市出差3晚住宿和餐补预算"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMPLETED"))
                .andExpect(jsonPath("$.grounded").value(true))
                .andReturn();
        JsonNode calcJson1 = objectMapper.readTree(calcRes1.getResponse().getContentAsString());
        assertThat(calcJson1.get("answer").asText()).contains("1950", "360", "2310");
        assertThat(calcJson1.get("stepTraces").size()).isGreaterThanOrEqualTo(4);

        // Replaying with same Idempotency-Key returns exact same runId
        MvcResult calcRes2 = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "帮我计算一线城市出差3晚住宿和餐补预算"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(calcRes2.getResponse().getContentAsString()).get("runId").asText())
                .isEqualTo(calcJson1.get("runId").asText());

        // 2. Sensitive Action -> AWAITING_APPROVAL -> MEMBER forbidden -> ADMIN approve (idempotent!)
        MvcResult noticeRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "请向全员发布《差旅报销标准更新通知》，提醒大家出差结束后15天内提交发票。"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApproval.status").value("PENDING"))
                .andExpect(jsonPath("$.pendingApproval.toolName").value("publish_policy_notice"))
                .andReturn();
        String approvalId = objectMapper.readTree(noticeRes.getResponse().getContentAsString())
                .path("pendingApproval").path("id").asText();

        // MEMBER cannot approve -> 403
        mockMvc.perform(post("/api/v1/agent/approvals/" + approvalId + "/decision")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true,\"comment\":\"self approve\"}"))
                .andExpect(status().isForbidden());

        // ADMIN approves -> executes tool & transitions to COMPLETED
        MvcResult approve1 = mockMvc.perform(post("/api/v1/agent/approvals/" + approvalId + "/decision")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true,\"comment\":\"合规，同意发布\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approval.status").value("APPROVED"))
                .andExpect(jsonPath("$.run.state").value("COMPLETED"))
                .andReturn();
        String firstResultJson = objectMapper.readTree(approve1.getResponse().getContentAsString())
                .path("approval").path("resultJson").asText();
        assertThat(firstResultJson).contains("PUBLISHED", "NOTICE-");

        // Re-submitting approval decision is strictly idempotent (same noticeId)
        MvcResult approve2 = mockMvc.perform(post("/api/v1/agent/approvals/" + approvalId + "/decision")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true,\"comment\":\"duplicate click\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(approve2.getResponse().getContentAsString())
                .path("approval").path("resultJson").asText())
                .isEqualTo(firstResultJson);

        // 3. Sensitive Action Rejected by ADMIN
        MvcResult rejectRunRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "发布《临时加班补贴通知》给全员员工"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AWAITING_APPROVAL"))
                .andReturn();
        String rejectApprovalId = objectMapper.readTree(rejectRunRes.getResponse().getContentAsString())
                .path("pendingApproval").path("id").asText();

        mockMvc.perform(post("/api/v1/agent/approvals/" + rejectApprovalId + "/decision")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":false,\"comment\":\"未经HR会签\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approval.status").value("REJECTED"))
                .andExpect(jsonPath("$.run.state").value("COMPLETED"))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("拒绝")));

        // 4. Security Regression: MEMBER interrupt + resume on sensitive AWAITING_APPROVAL MUST NOT bypass approval gate!
        MvcResult memberSensitiveRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "请向全员发布《信息安全合规通知》，要求密码90天轮换"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AWAITING_APPROVAL"))
                .andReturn();
        JsonNode memberSensitiveJson = objectMapper.readTree(memberSensitiveRes.getResponse().getContentAsString());
        String sensitiveRunId = memberSensitiveJson.get("runId").asText();
        String originalApprovalId = memberSensitiveJson.path("pendingApproval").path("id").asText();

        // MEMBER interrupts the awaiting-approval run -> INTERRUPTED
        mockMvc.perform(post("/api/v1/agent/runs/" + sensitiveRunId + "/interrupt")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("INTERRUPTED"))
                .andExpect(jsonPath("$.interruptRequested").value(true))
                .andExpect(jsonPath("$.checkpointJson").isNotEmpty());

        // MEMBER tries to resume -> MUST re-enter AWAITING_APPROVAL reusing SAME approval ID, NEVER execute tool!
        MvcResult blockedResume = mockMvc.perform(post("/api/v1/agent/runs/" + sensitiveRunId + "/resume")
                        .header("Authorization", "Bearer " + memberToken)
                        .header("Idempotency-Key", "resume-sensitive-" + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApproval.id").value(originalApprovalId))
                .andExpect(jsonPath("$.pendingApproval.status").value("PENDING"))
                .andReturn();
        assertThat(blockedResume.getResponse().getContentAsString()).doesNotContain("NOTICE-");

        // 5. RBAC Approvals Isolation: ADMIN creates ADMIN_ONLY notice -> MEMBER MUST NOT see ADMIN's approval!
        MvcResult adminOnlyNotice = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "请向仅管理员发布《高管审计机密通知》，本季度开展财务内审"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AWAITING_APPROVAL"))
                .andReturn();
        String adminApprovalId = objectMapper.readTree(adminOnlyNotice.getResponse().getContentAsString())
                .path("pendingApproval").path("id").asText();

        MvcResult memberApprovalsList = mockMvc.perform(get("/api/v1/agent/approvals")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(memberApprovalsList.getResponse().getContentAsString())
                .contains(originalApprovalId)
                .doesNotContain(adminApprovalId)
                .doesNotContain("高管审计机密通知");

        MvcResult adminApprovalsList = mockMvc.perform(get("/api/v1/agent/approvals")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(adminApprovalsList.getResponse().getContentAsString())
                .contains(originalApprovalId, adminApprovalId);

        // 6. Genuine Non-Sensitive Interrupt & Checkpoint Recovery to COMPLETED (rag_search workflow)
        MvcResult convCreate = mockMvc.perform(post("/api/v1/conversations")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Interrupt Resume RAG Test\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID convId = UUID.fromString(objectMapper.readTree(convCreate.getResponse().getContentAsString()).get("id").asText());
        Conversation conv = conversationRepository.findById(convId).orElseThrow();

        AgentRun inFlightRagRun = new AgentRun();
        inFlightRagRun.setWorkspaceId(conv.getWorkspaceId());
        inFlightRagRun.setUserId(conv.getUserId());
        inFlightRagRun.setConversationId(conv.getId());
        inFlightRagRun.setQueryText("一线城市出差住宿报销标准是多少？");
        inFlightRagRun.setState(AgentRunState.PLANNING);
        inFlightRagRun.setCurrentStep("plan_execution");
        inFlightRagRun = agentRunRepository.save(inFlightRagRun);

        mockMvc.perform(post("/api/v1/agent/runs/" + inFlightRagRun.getId() + "/interrupt")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("INTERRUPTED"))
                .andExpect(jsonPath("$.checkpointJson").isNotEmpty());

        MvcResult resumedRag = mockMvc.perform(post("/api/v1/agent/runs/" + inFlightRagRun.getId() + "/resume")
                        .header("Authorization", "Bearer " + memberToken)
                        .header("Idempotency-Key", "resume-rag-" + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMPLETED"))
                .andExpect(jsonPath("$.grounded").value(true))
                .andReturn();
        assertThat(objectMapper.readTree(resumedRag.getResponse().getContentAsString()).get("answer").asText())
                .contains("650");

        // 7. Real SSE Streaming endpoint emits granular event:step (running + done), status, citations, token, done AND anti-buffering proxy headers
        MvcResult asyncStart = mockMvc.perform(post("/api/v1/chat/stream")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "一线城市出差住宿报销标准是多少？"
                        ))))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult sseResult = mockMvc.perform(asyncDispatch(asyncStart))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();
        String sseBody = sseResult.getResponse().getContentAsString();
        assertThat(sseBody).contains("event:step", "event:status", "event:citations", "event:token", "event:done", "650");

        // Parse every event:step frame and verify running -> done lifecycle, Chinese titles, details, and durationMs
        List<JsonNode> stepFrames = new java.util.ArrayList<>();
        String[] blocks = sseBody.split("\\r?\\n\\r?\\n");
        for (String block : blocks) {
            if (block.contains("event:step")) {
                for (String line : block.split("\\r?\\n")) {
                    if (line.startsWith("data:")) {
                        stepFrames.add(objectMapper.readTree(line.substring(5).trim()));
                    }
                }
            }
        }
        assertThat(stepFrames).isNotEmpty();
        assertThat(stepFrames.get(0).path("stepId").asText()).isEqualTo("plan_execution");
        assertThat(stepFrames.get(0).path("status").asText()).isEqualTo("running");
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("plan_execution");
            assertThat(n.path("status").asText()).isEqualTo("running");
            assertThat(n.path("title").asText()).isEqualTo("理解问题并规划步骤");
        });
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("plan_execution");
            assertThat(n.path("status").asText()).isEqualTo("done");
            assertThat(n.path("toolName").asText()).isEqualTo("rag_search");
            assertThat(n.path("durationMs").isNumber()).isTrue();
        });
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("validate_tool_arguments");
            assertThat(n.path("status").asText()).isEqualTo("done");
            assertThat(n.path("title").asText()).isEqualTo("工具参数安检通过");
        });
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("execute_rag_search");
            assertThat(n.path("status").asText()).isEqualTo("running");
            assertThat(n.path("title").asText()).isEqualTo("混合检索企业知识库");
        });
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("execute_rag_search");
            assertThat(n.path("status").asText()).isEqualTo("done");
            assertThat(n.path("detail").asText()).contains("命中", "条切片", "最高分");
            assertThat(n.path("durationMs").isNumber()).isTrue();
        });
        assertThat(stepFrames).anySatisfy(n -> {
            assertThat(n.path("stepId").asText()).isEqualTo("synthesize_answer");
            assertThat(n.path("status").asText()).isEqualTo("done");
            assertThat(n.path("title").asText()).isEqualTo("回答生成完成");
            assertThat(n.path("detail").asText()).contains("tokens", "已溯源");
            assertThat(n.path("durationMs").isNumber()).isTrue();
        });
    }

    private String registerWorkspace(String name, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", name, "fullName", "Admin", "email", email, "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String createAndLoginMember(String adminToken, String email) throws Exception {
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email, "fullName", "Member", "password", "MemberPass123!",
                                "role", "MEMBER", "department", "ENGINEERING"
                        ))))
                .andExpect(status().isCreated());
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "MemberPass123!"))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private void waitUntilReady(String token, String docId) throws Exception {
        for (int i = 0; i < 40; i++) {
            MvcResult res = mockMvc.perform(get("/api/v1/documents/" + docId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn();
            if ("READY".equals(objectMapper.readTree(res.getResponse().getContentAsString()).get("status").asText())) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Doc not ready: " + docId);
    }
}
