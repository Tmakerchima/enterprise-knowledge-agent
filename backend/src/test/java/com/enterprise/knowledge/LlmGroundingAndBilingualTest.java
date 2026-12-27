package com.enterprise.knowledge;

import com.enterprise.knowledge.agent.AgentExecutionService;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.OpenAiCompatibleAiClient;
import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.rag.BilingualQueryExpander;
import com.enterprise.knowledge.rag.ConversationalQueryRewriter;
import com.enterprise.knowledge.rag.ConversationalQueryRewriter.RewriteResult;
import com.enterprise.knowledge.rag.PromptBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LlmGroundingAndBilingualTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BilingualQueryExpander queryExpander;

    @Test
    void systemPromptExplicitlyPreventsLlmRbacSelfCensorshipOnAuthorizedChunks() {
        assertThat(PromptBuilder.SYSTEM_PROMPT)
                .contains("已由后端系统严格完成多租户隔离与 RBAC 角色权限校验")
                .contains("ADMIN_ONLY")
                .contains("绝不可因文本内的密级标签而拒绝回答")
                .contains("通用分级/分类规则")
                .contains("严禁编造原文中不存在的特殊补贴");
    }

    @Test
    void partialGroundedAnswerWithCitationsIsNotTreatedAsFullRefusal() {
        // Pure refusal -> true
        assertThat(AgentExecutionService.isFullRefusalAnswer("根据现有企业知识库资料，无法确认该问题。")).isTrue();
        assertThat(AgentExecutionService.isFullRefusalAnswer("当前文档中无法确认该问题。")).isTrue();
        assertThat(AgentExecutionService.isFullRefusalAnswer("")).isTrue();

        // Grounded answer with [1]/[5] citations + footnote caveat -> false (citations MUST be preserved!)
        String partialWithCitations = """
                根据 Netflix 企业文化备忘录 [1]，其核心原则包括自由与责任（Freedom and Responsibility）和 Keeper Test [5]。
                注：关于具体薪酬细则，当前片段无法确认该问题。
                """;
        assertThat(AgentExecutionService.isFullRefusalAnswer(partialWithCitations)).isFalse();
    }

    @Test
    void chineseQueryRetrievesEnglishAppleBusinessConductClausesViaBilingualExpansion() throws Exception {
        List<String> aliases = queryExpander.expandEnglishAliases("Apple 商业行为准则对利益冲突和礼品收受有什么规定？");
        assertThat(aliases).contains("conflict", "interest", "gift", "gifts", "conduct");

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "Apple Test " + suffix,
                                "fullName", "Admin",
                                "email", "apple-admin-" + suffix + "@corp.test",
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(regRes.getResponse().getContentAsString()).get("accessToken").asText();

        String englishAppleDoc = """
                # [Apple] Business Conduct Policy
                - Access Level: ADMIN_ONLY

                ## Workplace Culture
                Apple expects respectful teamwork across every retail store and corporate office globally.

                ## Conflicts of Interest
                Employees must avoid any conflict of interest where personal financial or family interests interfere with Apple business judgment, and must promptly disclose outside investments or vendor relationships.

                ## Gifts and Entertainment
                Apple employees may never solicit gifts or favors from suppliers. Modest business meals or gifts of nominal value require strict compliance with Business Conduct guidelines and anti-bribery rules.
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file", "apple-business-conduct.md", "text/markdown", englishAppleDoc.getBytes(StandardCharsets.UTF_8));
        MvcResult upRes = mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(file)
                        .param("title", "[Apple] Business Conduct Policy")
                        .param("accessLevel", "ADMIN_ONLY")
                        .param("category", "COMPLIANCE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andReturn();
        String docId = objectMapper.readTree(upRes.getResponse().getContentAsString()).get("id").asText();

        for (int i = 0; i < 40; i++) {
            MvcResult r = mockMvc.perform(get("/api/v1/documents/" + docId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn();
            if ("READY".equals(objectMapper.readTree(r.getResponse().getContentAsString()).get("status").asText())) {
                break;
            }
            Thread.sleep(100);
        }

        // Query purely in Chinese (except "Apple") -> must pull actual English Conflicts of Interest & Gifts clauses!
        MvcResult searchRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "Apple 商业行为准则对利益冲突和礼品收受有什么规定？",
                                "mode", "HYBRID",
                                "topK", 3
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalHits").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();
        String body = searchRes.getResponse().getContentAsString();
        assertThat(body).contains("Conflicts of Interest", "Gifts and Entertainment");

        // Chat ask must also be grounded=true with citations
        mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "Apple 商业行为准则对利益冲突和礼品收受有什么规定？"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations.length()").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    @Test
    void multiTurnFollowUpRewritesAndRetrievesTravelPolicyWhileUnrelatedTopicStillRefuses() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "MultiTurn Corp " + suffix,
                                "fullName", "Admin",
                                "email", "mt-admin-" + suffix + "@corp.test",
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(regRes.getResponse().getContentAsString()).get("accessToken").asText();

        // Upload real 02-travel-reimbursement-policy.md from demo-docs
        byte[] travelPolicyBytes = Files.readAllBytes(Paths.get("../demo-docs/02-travel-reimbursement-policy.md"));
        MockMultipartFile file = new MockMultipartFile(
                "file", "02-travel-reimbursement-policy.md", "text/markdown", travelPolicyBytes);
        MvcResult upRes = mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(file)
                        .param("title", "星辰智联科技有限公司差旅管理与报销制度")
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("category", "TRAVEL")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andReturn();
        String docId = objectMapper.readTree(upRes.getResponse().getContentAsString()).get("id").asText();
        for (int i = 0; i < 40; i++) {
            MvcResult r = mockMvc.perform(get("/api/v1/documents/" + docId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn();
            if ("READY".equals(objectMapper.readTree(r.getResponse().getContentAsString()).get("status").asText())) {
                break;
            }
            Thread.sleep(100);
        }

        // Turn 1: Standalone question -> zero rewrite overhead, grounded=true
        MvcResult turn1Res = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "公司的差旅住宿报销标准是多少？"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();
        JsonNode turn1 = objectMapper.readTree(turn1Res.getResponse().getContentAsString());
        String conversationId = turn1.path("conversationId").asText();
        assertThat(turn1.path("stepTraces").toString()).doesNotContain("rewrite_query");

        // Turn 2: Contextual follow-up in SAME conversation -> rewrites query, retrieves travel policy, grounded=true, records rewrite_query trace!
        MvcResult turn2Res = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "conversationId", conversationId,
                                "message", "如果我是去西藏呢 那么算几线城市"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();
        JsonNode turn2 = objectMapper.readTree(turn2Res.getResponse().getContentAsString());
        assertThat(turn2.path("citations").toString()).contains("02-travel-reimbursement-policy.md");
        boolean foundRewriteTrace = false;
        for (JsonNode trace : turn2.path("stepTraces")) {
            if ("rewrite_query".equals(trace.path("stepName").asText())) {
                foundRewriteTrace = true;
                assertThat(trace.path("outputJson").asText()).contains("effectiveQuery", "差旅", "西藏");
            }
        }
        assertThat(foundRewriteTrace).isTrue();

        // Also verify SSE stream emits live event:step for rewrite_query
        MvcResult asyncStart = mockMvc.perform(post("/api/v1/chat/stream")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "conversationId", conversationId,
                                "message", "那如果是去新疆呢 住宿能报多少"
                        ))))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult sseResult = mockMvc.perform(asyncDispatch(asyncStart))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(sseResult.getResponse().getContentAsString())
                .contains("event:step", "\"stepId\":\"rewrite_query\"", "结合上文补全追问", "改写为独立检索句");

        // Turn 3: Completely unrelated topic in SAME conversation -> MUST NOT falsely merge travel policy, MUST refuse cleanly!
        MvcResult turn3Res = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "conversationId", conversationId,
                                "message", "公司食堂每周三的菜单是什么？"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.citations.length()").value(0))
                .andReturn();
        JsonNode turn3 = objectMapper.readTree(turn3Res.getResponse().getContentAsString());
        assertThat(turn3.path("answer").asText()).contains("无法确认该问题");
        assertThat(turn3.path("stepTraces").toString()).doesNotContain("rewrite_query");
    }

    @Test
    void conversationalQueryRewriterUsesConfiguredLlmAndGracefullyFallsBackOnError() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        try {
            server.createContext("/ok/chat/completions", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String rewritten = body.contains("公司食堂每周三的菜单是什么？")
                        ? "公司食堂每周三的菜单是什么？"
                        : "公司差旅住宿报销标准中，去西藏出差算几线城市、住宿标准是多少？";
                String json = """
                        {"choices":[{"message":{"content":"%s"}}],"usage":{"prompt_tokens":45,"completion_tokens":18,"total_tokens":63}}
                        """.formatted(rewritten);
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.createContext("/fail/chat/completions", exchange -> {
                byte[] err = "{\"error\":\"upstream overloaded\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, err.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(err);
                }
            });
            server.start();

            AppProperties props = new AppProperties();
            AiUsageService usageService = new AiUsageService(
                    Mockito.mock(com.enterprise.knowledge.repository.ApiUsageLogRepository.class), props);

            AppProperties.Ai okCfg = new AppProperties.Ai();
            okCfg.setApiKey("sk-test-valid-key");
            okCfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/ok");
            okCfg.setChatModel("deepseek-flash");
            okCfg.setTimeoutSeconds(3);
            okCfg.setMaxRetries(0);

            ConversationalQueryRewriter llmRewriter = new ConversationalQueryRewriter(
                    new OpenAiCompatibleAiClient(okCfg, objectMapper, usageService), usageService);

            List<AiMessage> history = List.of(
                    new AiMessage("user", "公司的差旅住宿报销标准是多少？"),
                    new AiMessage("assistant", "一线城市650元/晚，新一线及省会城市480元/晚，其他城市350元/晚 [1]。")
            );

            // 1. Turn 1 (empty history) -> fast gate short-circuit (zero LLM call)
            RewriteResult turn1 = llmRewriter.rewrite("公司的差旅住宿报销标准是多少？", List.of());
            assertThat(turn1.rewritten()).isFalse();
            assertThat(turn1.effectiveQuery()).isEqualTo("公司的差旅住宿报销标准是多少？");

            // 2. Follow-up -> LLM contextualizes cleanly
            RewriteResult followUp = llmRewriter.rewrite("如果我是去西藏呢 那么算几线城市", history);
            assertThat(followUp.rewritten()).isTrue();
            assertThat(followUp.reason()).isEqualTo("llm_contextual_rewrite");
            assertThat(followUp.effectiveQuery()).contains("差旅住宿报销标准", "西藏");

            // 3. Unrelated topic -> LLM keeps original unchanged -> rewritten=false
            RewriteResult unrelated = llmRewriter.rewrite("公司食堂每周三的菜单是什么？", history);
            assertThat(unrelated.rewritten()).isFalse();
            assertThat(unrelated.effectiveQuery()).isEqualTo("公司食堂每周三的菜单是什么？");

            // 4. LLM 500 failure -> gracefully falls back to deterministic heuristic without throwing
            AppProperties.Ai failCfg = new AppProperties.Ai();
            failCfg.setApiKey("sk-test-valid-key");
            failCfg.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/fail");
            failCfg.setChatModel("deepseek-flash");
            failCfg.setTimeoutSeconds(2);
            failCfg.setMaxRetries(0);
            ConversationalQueryRewriter fallbackRewriter = new ConversationalQueryRewriter(
                    new OpenAiCompatibleAiClient(failCfg, objectMapper, usageService));

            RewriteResult fallback = fallbackRewriter.rewrite("如果我是去西藏呢 那么算几线城市", history);
            assertThat(fallback.rewritten()).isTrue();
            assertThat(fallback.reason()).isEqualTo("heuristic_contextual_rewrite");
            assertThat(fallback.effectiveQuery()).contains("差旅住宿报销标准", "西藏");
        } finally {
            server.stop(0);
        }
    }
}
