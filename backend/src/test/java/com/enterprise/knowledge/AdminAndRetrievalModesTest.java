package com.enterprise.knowledge;

import com.enterprise.knowledge.admin.DemoWorkspaceSeeder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAndRetrievalModesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DemoWorkspaceSeeder seeder;

    @Test
    void hybridVectorKeywordRetrievalModesAndAdminAnalyticsEndpointsWork() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "ops-admin-" + suffix + "@corp.test";
        String memberEmail = "ops-member-" + suffix + "@corp.test";

        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "Ops Corp " + suffix,
                                "fullName", "Ops Admin",
                                "email", adminEmail,
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        String adminToken = regJson.get("accessToken").asText();
        UUID workspaceId = UUID.fromString(regJson.path("workspace").path("id").asText());
        UUID adminId = UUID.fromString(regJson.path("user").path("id").asText());

        // Create member user
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", memberEmail, "fullName", "Ops Member",
                                "password", "MemberPass123!", "role", "MEMBER", "department", "SUPPORT"
                        ))))
                .andExpect(status().isCreated());
        MvcResult memLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", memberEmail, "password", "MemberPass123!"))))
                .andExpect(status().isOk()).andReturn();
        String memberToken = objectMapper.readTree(memLogin.getResponse().getContentAsString()).get("accessToken").asText();

        // Seed all 5 demo docs into this workspace
        Path docsDir = seeder.resolveDemoDocsDirectory("../demo-docs");
        seeder.ingestPolicyDirectory(workspaceId, adminId, docsDir);

        // Test HYBRID, VECTOR, KEYWORD retrieval modes
        for (String mode : new String[]{"HYBRID", "VECTOR", "KEYWORD"}) {
            MvcResult res = mockMvc.perform(post("/api/v1/knowledge/search")
                            .header("Authorization", "Bearer " + memberToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "query", "一线城市出差酒店住宿标准是多少",
                                    "mode", mode,
                                    "topK", 3
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value(mode))
                    .andExpect(jsonPath("$.totalHits").value(org.hamcrest.Matchers.greaterThan(0)))
                    .andReturn();
            assertThat(res.getResponse().getContentAsString()).contains("02-travel-reimbursement-policy.md");
        }

        // Also test explicit category filter (findReadyPermittedChunksByCategory) alongside null category
        MvcResult catRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "一线城市出差酒店住宿标准是多少",
                                "mode", "HYBRID",
                                "category", "travel",
                                "topK", 3
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalHits").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();
        assertThat(catRes.getResponse().getContentAsString()).contains("02-travel-reimbursement-policy.md");

        // Flagship short query must preserve complete hotel tier table (650/480/350/30%) and backtick filenames
        MvcResult flagshipRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"公司的差旅住宿报销标准是多少？\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andReturn();
        String flagshipAnswer = objectMapper.readTree(flagshipRes.getResponse().getContentAsString()).get("answer").asText();
        assertThat(flagshipAnswer).contains("650", "480", "350", "30%", "`02-travel-reimbursement-policy.md`");

        // Document catalog tool via chat ask
        MvcResult catalogRes = mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"知识库里有哪些文档？\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMPLETED"))
                .andReturn();
        String catalogAnswer = objectMapper.readTree(catalogRes.getResponse().getContentAsString()).get("answer").asText();
        // SUPPORT MEMBER sees 3 ALL_EMPLOYEES docs, NEVER FINANCE or ADMIN_ONLY docs!
        assertThat(catalogAnswer).contains("01-employee-handbook.md", "02-travel-reimbursement-policy.md", "04-product-aftersales-policy.md");
        assertThat(catalogAnswer).doesNotContain("03-finance-expense-guidelines.md", "05-contract-management-policy.md");

        // Tool registry endpoint exposes all 4 tools with JSON schemas
        mockMvc.perform(get("/api/v1/agent/tools").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        // Agent runs list endpoint
        mockMvc.perform(get("/api/v1/agent/runs").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // Admin overview & retrieval logs
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDocuments").value(5))
                .andExpect(jsonPath("$.readyDocuments").value(5))
                .andExpect(jsonPath("$.totalUsers").value(2))
                .andExpect(jsonPath("$.totalQueries").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));

        mockMvc.perform(get("/api/v1/admin/retrieval-logs").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));

        // Admin usage & evaluation (forbidden for MEMBER, allowed for ADMIN)
        mockMvc.perform(get("/api/v1/admin/usage").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/usage").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTokens").value(org.hamcrest.Matchers.greaterThan(0)));

        mockMvc.perform(get("/api/v1/admin/evaluation").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/evaluation").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(18))
                .andExpect(jsonPath("$.rbacLeakCount").value(0))
                .andExpect(jsonPath("$.crossTenantLeakCount").value(0));
    }
}
