package com.enterprise.knowledge;

import com.enterprise.knowledge.agent.AgentExecutionService;
import com.enterprise.knowledge.rag.BilingualQueryExpander;
import com.enterprise.knowledge.rag.PromptBuilder;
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
                .contains("绝不可因文本内的密级标签而拒绝回答");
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
}
