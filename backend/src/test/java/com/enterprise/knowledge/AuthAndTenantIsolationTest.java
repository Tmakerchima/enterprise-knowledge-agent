package com.enterprise.knowledge;

import com.enterprise.knowledge.config.AppProperties;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndTenantIsolationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppProperties appProperties;

    @Test
    void demoStatusExposesConfiguredPasswordsOnlyWhenSeedAndAutofillEnabled() throws Exception {
        AppProperties.Demo demo = appProperties.getDemo();
        boolean origSeed = demo.isSeedEnabled();
        boolean origAutofill = demo.isAutofillEnabled();
        String origGlobalPwd = demo.getGlobalAdminPassword();
        String origAdminPwd = demo.getAdminPassword();
        String origFinancePwd = demo.getFinancePassword();
        String origMemberPwd = demo.getMemberPassword();

        try {
            // 1. Seed disabled -> exposes nothing
            demo.setSeedEnabled(false);
            mockMvc.perform(get("/api/v1/auth/demo-status"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(false))
                    .andExpect(jsonPath("$.accounts.length()").value(0));

            // 2. Seed enabled + autofill enabled -> returns all 4 configured passwords (with fallback to adminPwd)
            demo.setSeedEnabled(true);
            demo.setAutofillEnabled(true);
            demo.setGlobalAdminPassword("TestGlobal!1");
            demo.setAdminPassword("TestAdmin!2");
            demo.setFinancePassword(""); // should fall back to adminPassword
            demo.setMemberPassword("TestMember!4");

            mockMvc.perform(get("/api/v1/auth/demo-status"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(true))
                    .andExpect(jsonPath("$.accounts.length()").value(4))
                    .andExpect(jsonPath("$.accounts[0].role").value("GLOBAL_ADMIN"))
                    .andExpect(jsonPath("$.accounts[0].demoPassword").value("TestGlobal!1"))
                    .andExpect(jsonPath("$.accounts[1].demoPassword").value("TestAdmin!2"))
                    .andExpect(jsonPath("$.accounts[2].demoPassword").value("TestAdmin!2"))
                    .andExpect(jsonPath("$.accounts[3].demoPassword").value("TestMember!4"));

            // 3. Seed enabled + autofill disabled -> demoPassword omitted / absent
            demo.setAutofillEnabled(false);
            mockMvc.perform(get("/api/v1/auth/demo-status"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(true))
                    .andExpect(jsonPath("$.accounts.length()").value(4))
                    .andExpect(jsonPath("$.accounts[0].demoPassword").doesNotExist())
                    .andExpect(jsonPath("$.accounts[1].demoPassword").doesNotExist())
                    .andExpect(jsonPath("$.accounts[2].demoPassword").doesNotExist())
                    .andExpect(jsonPath("$.accounts[3].demoPassword").doesNotExist());
        } finally {
            demo.setSeedEnabled(origSeed);
            demo.setAutofillEnabled(origAutofill);
            demo.setGlobalAdminPassword(origGlobalPwd);
            demo.setAdminPassword(origAdminPwd);
            demo.setFinancePassword(origFinancePwd);
            demo.setMemberPassword(origMemberPwd);
        }
    }

    @Test
    void healthEndpointIsPublicAndReportsHonestProviderStatus() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"))
                .andExpect(jsonPath("$.vectorStoreMode").value("jdbc"))
                .andExpect(jsonPath("$.aiProvider").value("local-test"))
                .andExpect(jsonPath("$.aiConfigured").value(false))
                .andExpect(jsonPath("$.chatModel").value("local-test-extractive-v1"))
                .andExpect(jsonPath("$.embeddingProvider").value("local-test"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void registerLoginMeAndWorkspaceUserManagementWorkWithRbac() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-" + suffix + "@alpha.test";

        // Register workspace + ADMIN
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "Alpha Corp " + suffix,
                                "fullName", "Alice Admin",
                                "email", adminEmail,
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.workspace.name").value("Alpha Corp " + suffix))
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String adminToken = regJson.get("accessToken").asText();

        // Duplicate registration fails with 409
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "Dup Corp",
                                "fullName", "Dup",
                                "email", adminEmail,
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        // Invalid login fails with 400
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", adminEmail,
                                "password", "WrongPassword!"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        // Unauthenticated /me fails with 401
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Authenticated /me succeeds
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(adminEmail));

        // ADMIN creates MEMBER user
        String memberEmail = "member-" + suffix + "@alpha.test";
        MvcResult createUserRes = mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", memberEmail,
                                "fullName", "Bob Engineer",
                                "password", "MemberPass123!",
                                "role", "MEMBER",
                                "department", "ENGINEERING"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.department").value("ENGINEERING"))
                .andReturn();
        String memberId = objectMapper.readTree(createUserRes.getResponse().getContentAsString()).get("id").asText();

        // Login as MEMBER
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", memberEmail,
                                "password", "MemberPass123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String memberToken = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("accessToken").asText();

        // MEMBER cannot create users -> 403
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "unauth-" + suffix + "@alpha.test",
                                "fullName", "Nope",
                                "password", "MemberPass123!",
                                "role", "MEMBER",
                                "department", "GENERAL"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // ADMIN upgrades MEMBER department to FINANCE
        mockMvc.perform(patch("/api/v1/workspace/users/" + memberId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "department", "FINANCE"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.department").value("FINANCE"));

        // Live JWT filter immediately reflects updated department
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.department").value("FINANCE"));
    }

    @Test
    void strictCrossTenantIsolationPreventsAllDataLeakage() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tokenA = registerAndGetToken("Tenant A " + suffix, "adminA-" + suffix + "@ta.test");
        String tokenB = registerAndGetToken("Tenant B " + suffix, "adminB-" + suffix + "@tb.test");

        // Tenant A uploads a proprietary policy doc
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "secret-alpha-policy.md",
                "text/markdown",
                "# 机密研发补贴\nTenant A 独有研发补贴标准为每人每月 9876 元。".getBytes(StandardCharsets.UTF_8)
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(file)
                        .param("title", "Tenant A Secret Policy")
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("category", "HR")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isAccepted())
                .andReturn();
        String docAId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asText();

        // Wait briefly for async ingestion to complete
        waitUntilDocumentReady(tokenA, docAId);

        // Tenant A creates a conversation
        MvcResult convRes = mockMvc.perform(post("/api/v1/conversations")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Tenant A Private Chat\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String convAId = objectMapper.readTree(convRes.getResponse().getContentAsString()).get("id").asText();

        // Tenant B sees ZERO documents from Tenant A
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Tenant B direct access to Tenant A document & chunks returns 404
        mockMvc.perform(get("/api/v1/documents/" + docAId).header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/documents/" + docAId + "/chunks").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Tenant B direct access to Tenant A conversation returns 404
        mockMvc.perform(get("/api/v1/conversations/" + convAId).header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Tenant B hybrid search returns ZERO hits and does not leak "9876"
        MvcResult searchRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "Tenant A 独有研发补贴标准是多少？",
                                "mode", "HYBRID",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalHits").value(0))
                .andReturn();
        assertThat(searchRes.getResponse().getContentAsString()).doesNotContain("9876");

        // Tenant B chat ask refuses cleanly with grounded=false
        MvcResult askRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "Tenant A 独有研发补贴标准是多少？"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andReturn();
        String answerB = objectMapper.readTree(askRes.getResponse().getContentAsString()).get("answer").asText();
        assertThat(answerB).contains("无法确认");
        assertThat(answerB).doesNotContain("9876");
    }

    private String registerAndGetToken(String workspaceName, String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", workspaceName,
                                "fullName", "Admin User",
                                "email", email,
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private void waitUntilDocumentReady(String token, String docId) throws Exception {
        for (int i = 0; i < 40; i++) {
            MvcResult res = mockMvc.perform(get("/api/v1/documents/" + docId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String status = objectMapper.readTree(res.getResponse().getContentAsString()).get("status").asText();
            if ("READY".equals(status)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Document " + docId + " did not reach READY state in time");
    }
}
