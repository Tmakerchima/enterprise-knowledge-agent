package com.enterprise.knowledge;

import com.enterprise.knowledge.admin.DemoWorkspaceSeeder;
import com.enterprise.knowledge.document.DocumentIngestionService;
import com.enterprise.knowledge.document.DocumentService;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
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
import java.nio.file.Path;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GlobalAdminAndMultiTenantSplitTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DemoWorkspaceSeeder seeder;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentIngestionService ingestionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Test
    void rehomesThirdPartyDocsEnforcesStrictTenantIsolationAndSupportsGlobalAdmin() throws Exception {
        String pwd = "SplitTestPass2026!";
        Path docsDir = seeder.resolveDemoDocsDirectory("../demo-docs");
        assertThat(docsDir).isNotNull();

        // 1. Seed GLOBAL_ADMIN workspace + StarLink Tech workspace (5 StarLink policy docs)
        seeder.seedGlobalAdminWorkspace("global-admin@knowledge.demo", pwd);
        Workspace starlink = seeder.seedDemoWorkspace(
                "星辰智联科技有限公司（演示空间）",
                "admin@starlinktech.demo", pwd,
                "finance@starlinktech.demo", pwd,
                "member@starlinktech.demo", pwd,
                docsDir
        );
        User starlinkAdmin = userRepository.findByEmailIgnoreCase("admin@starlinktech.demo").orElseThrow();

        // 2. Simulate pre-migration live Render DB state: ingest 3 third-party docs inside starlink-tech-demo
        Document gitlabDoc = documentService.createAndIngestSynchronously(
                starlink.getId(), starlinkAdmin.getId(),
                "02-gitlab-all-remote-guide.md",
                "[GitLab] 全远程办公与手册优先制度指南 (All-Remote Guide)",
                DocumentAccessLevel.ALL_EMPLOYEES, "REMOTE",
                "# [GitLab] All-Remote Guide\n\nGitLab operates 100% all-remote with asynchronous handbook-first collaboration.".getBytes(StandardCharsets.UTF_8)
        );
        ingestionService.ingestNow(gitlabDoc.getId(), starlink.getId(), starlinkAdmin.getId());

        Document googleDoc = documentService.createAndIngestSynchronously(
                starlink.getId(), starlinkAdmin.getId(),
                "25-google-code-of-conduct.md",
                "[Google] 商业行为准则 (Code of Conduct)",
                DocumentAccessLevel.ADMIN_ONLY, "COMPLIANCE",
                "# [Google] Code of Conduct\n\nGoogle prohibits undisclosed conflicts of interest and improper corporate gifts.".getBytes(StandardCharsets.UTF_8)
        );
        ingestionService.ingestNow(googleDoc.getId(), starlink.getId(), starlinkAdmin.getId());

        Document netflixDoc = documentService.createAndIngestSynchronously(
                starlink.getId(), starlinkAdmin.getId(),
                "47-netflix-culture-memo.md",
                "[Netflix] 企业文化备忘录 (Netflix Culture Memo)",
                DocumentAccessLevel.ALL_EMPLOYEES, "CULTURE",
                "# [Netflix] Culture Memo\n\nNetflix Culture emphasizes Freedom and Responsibility and applies the Keeper Test for talent density.".getBytes(StandardCharsets.UTF_8)
        );
        ingestionService.ingestNow(netflixDoc.getId(), starlink.getId(), starlinkAdmin.getId());

        // 3. Run idempotent live DB re-homing
        int movedFirstRun = seeder.rehomeThirdPartyEnterpriseDocs(starlink.getId());
        assertThat(movedFirstRun).isEqualTo(3);

        // Second run must be strictly idempotent (0 moved, no errors)
        int movedSecondRun = seeder.rehomeThirdPartyEnterpriseDocs(starlink.getId());
        assertThat(movedSecondRun).isZero();

        // Duplicate-handling branch inside TransactionTemplate: re-inserting an identical GitLab doc into StarLink
        // and calling rehomeThirdPartyEnterpriseDocs cleanly deletes the duplicate without TransactionRequiredException!
        Document dupGitlab = documentService.createAndIngestSynchronously(
                starlink.getId(), starlinkAdmin.getId(),
                "02-gitlab-all-remote-guide.md",
                "[GitLab] 全远程办公与手册优先制度指南 (All-Remote Guide)",
                DocumentAccessLevel.ALL_EMPLOYEES, "REMOTE",
                "# [GitLab] All-Remote Guide\n\nGitLab operates 100% all-remote with asynchronous handbook-first collaboration.".getBytes(StandardCharsets.UTF_8)
        );
        ingestionService.ingestNow(dupGitlab.getId(), starlink.getId(), starlinkAdmin.getId());
        assertThat(seeder.rehomeThirdPartyEnterpriseDocs(starlink.getId())).isZero();

        // Verify chunks moved into target enterprise workspaces AND kept non-empty embeddings!
        Workspace gitlabWs = workspaceRepository.findBySlug("gitlab-inc").orElseThrow();
        Workspace googleWs = workspaceRepository.findBySlug("google-llc").orElseThrow();
        Workspace netflixWs = workspaceRepository.findBySlug("netflix-inc").orElseThrow();

        List<DocumentChunk> netflixChunks = chunkRepository.findByWorkspaceIdAndDocumentIdOrderByChunkIndexAsc(
                netflixWs.getId(), netflixDoc.getId());
        assertThat(netflixChunks).isNotEmpty();
        assertThat(netflixChunks.get(0).getEmbeddingJson()).startsWith("[");

        // 4. Login all 4 demo tiers
        String globalToken = login("global-admin@knowledge.demo", pwd);
        String starlinkAdminToken = login("admin@starlinktech.demo", pwd);
        String financeToken = login("finance@starlinktech.demo", pwd);
        String memberToken = login("member@starlinktech.demo", pwd);

        // 5. Verify StarLink Tech ADMIN is strictly isolated to StarLink Tech's 5 docs / 48 chunks!
        mockMvc.perform(get("/api/v1/workspaces").header("Authorization", "Bearer " + starlinkAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value("starlink-tech-demo"));

        MvcResult slDocsRes = mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + starlinkAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andReturn();
        assertThat(slDocsRes.getResponse().getContentAsString())
                .doesNotContain("GitLab", "Google", "Netflix");

        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", "Bearer " + starlinkAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDocuments").value(5))
                .andExpect(jsonPath("$.totalChunks").value(48))
                .andExpect(jsonPath("$.workspaceCount").value(1))
                .andExpect(jsonPath("$.globalScope").value(false));

        // FINANCE sees 4 StarLink docs, MEMBER sees 3 StarLink docs
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + financeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // StarLink ADMIN searching for GitLab / Netflix across HYBRID, VECTOR, KEYWORD NEVER sees external tenant chunks
        for (String mode : new String[]{"HYBRID", "VECTOR", "KEYWORD"}) {
            MvcResult sr = mockMvc.perform(post("/api/v1/knowledge/search")
                            .header("Authorization", "Bearer " + starlinkAdminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "query", "Netflix Keeper Test Freedom Responsibility",
                                    "mode", mode,
                                    "topK", 5
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode resultsNode = objectMapper.readTree(sr.getResponse().getContentAsString()).path("results");
            assertThat(resultsNode.toString()).doesNotContain("Netflix", "Keeper Test", "GitLab", "Google");
            for (JsonNode hit : resultsNode) {
                assertThat(hit.path("workspaceId").asText()).isEqualTo(starlink.getId().toString());
            }
            if ("KEYWORD".equals(mode)) {
                assertThat(resultsNode.size()).isZero();
            }
        }

        // StarLink ADMIN asking chat about Netflix Keeper Test -> grounded=false refusal
        mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + starlinkAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Netflix Keeper Test 是什么？"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false));

        // 6. Strict Non-Global Guardrails: passing another workspaceId -> 403 FORBIDDEN
        mockMvc.perform(get("/api/v1/documents")
                        .param("workspaceId", gitlabWs.getId().toString())
                        .header("Authorization", "Bearer " + starlinkAdminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + starlinkAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "GitLab All-Remote",
                                "mode", "HYBRID",
                                "workspaceId", gitlabWs.getId().toString()
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + starlinkAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "GitLab All-Remote",
                                "workspaceId", gitlabWs.getId().toString()
                        ))))
                .andExpect(status().isForbidden());

        MockMultipartFile illegalUpload = new MockMultipartFile(
                "file", "hack.md", "text/markdown", "# Hack\nAttempt".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(illegalUpload)
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("targetWorkspaceId", googleWs.getId().toString())
                        .header("Authorization", "Bearer " + starlinkAdminToken))
                .andExpect(status().isForbidden());

        // Privilege Escalation Guard: Tenant ADMIN cannot create or promote GLOBAL_ADMIN!
        String escalationEmail = "escalate-" + UUID.randomUUID().toString().substring(0, 6) + "@starlinktech.demo";
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + starlinkAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", escalationEmail,
                                "fullName", "Escalator",
                                "password", "StrongPass123!",
                                "role", "GLOBAL_ADMIN",
                                "department", "GENERAL"
                        ))))
                .andExpect(status().isForbidden());

        User starlinkMember = userRepository.findByEmailIgnoreCase("member@starlinktech.demo").orElseThrow();
        mockMvc.perform(patch("/api/v1/workspace/users/" + starlinkMember.getId())
                        .header("Authorization", "Bearer " + starlinkAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"GLOBAL_ADMIN\"}"))
                .andExpect(status().isForbidden());

        // 7. GLOBAL_ADMIN Capabilities: all workspaces, cross-tenant search, scoped search, upload to target workspace
        MvcResult wsListRes = mockMvc.perform(get("/api/v1/workspaces").header("Authorization", "Bearer " + globalToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode wsListJson = objectMapper.readTree(wsListRes.getResponse().getContentAsString());
        assertThat(wsListJson.size()).isGreaterThanOrEqualTo(13); // global-platform + starlink + 11 enterprises

        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", "Bearer " + globalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalScope").value(true))
                .andExpect(jsonPath("$.workspaceCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(13)))
                .andExpect(jsonPath("$.totalDocuments").value(org.hamcrest.Matchers.greaterThanOrEqualTo(8)));

        // GLOBAL_ADMIN documents list across all tenants + filtered by single tenant
        mockMvc.perform(get("/api/v1/documents")
                        .param("workspaceId", gitlabWs.getId().toString())
                        .header("Authorization", "Bearer " + globalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].workspaceName").value("GitLab Inc."));

        // GLOBAL_ADMIN global search finds Netflix across tenants with workspaceName populated
        mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + globalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "Netflix Culture Keeper Test Freedom Responsibility",
                                "mode", "HYBRID",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalHits").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.results[0].workspaceName").value("Netflix Inc."));

        // GLOBAL_ADMIN scoped search to GitLab does NOT return Netflix
        MvcResult scopedGitlab = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + globalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "Netflix Culture Keeper Test",
                                "mode", "HYBRID",
                                "workspaceId", gitlabWs.getId().toString(),
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode scopedResults = objectMapper.readTree(scopedGitlab.getResponse().getContentAsString()).path("results");
        assertThat(scopedResults.toString()).doesNotContain("Netflix Inc.", "Keeper Test");
        for (JsonNode hit : scopedResults) {
            assertThat(hit.path("workspaceId").asText()).isEqualTo(gitlabWs.getId().toString());
        }

        // GLOBAL_ADMIN chat ask across all tenants cites Netflix Inc.
        mockMvc.perform(post("/api/v1/chat/ask")
                        .header("Authorization", "Bearer " + globalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "Netflix Culture Memo 和 Keeper Test 是什么？"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.citations[0].workspaceName").value("Netflix Inc."));

        // GLOBAL_ADMIN uploading directly to targetWorkspaceId=Google LLC succeeds!
        MockMultipartFile googleExtra = new MockMultipartFile(
                "file", "google-eng-extra.md", "text/markdown",
                "# [Google] Eng Review Guide\nCode reviews improve readability and maintainability.".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(googleExtra)
                        .param("title", "[Google] Eng Review Guide")
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("category", "ENGINEERING")
                        .param("targetWorkspaceId", googleWs.getId().toString())
                        .header("Authorization", "Bearer " + globalToken))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.workspaceId").value(googleWs.getId().toString()))
                .andExpect(jsonPath("$.workspaceName").value("Google LLC"));

        // GLOBAL_ADMIN can run /api/v1/admin/evaluation cleanly against StarLink Tech 18/18 benchmark
        mockMvc.perform(get("/api/v1/admin/evaluation").header("Authorization", "Bearer " + globalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(18))
                .andExpect(jsonPath("$.passedCases").value(18))
                .andExpect(jsonPath("$.rbacLeakCount").value(0))
                .andExpect(jsonPath("$.crossTenantLeakCount").value(0));
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
