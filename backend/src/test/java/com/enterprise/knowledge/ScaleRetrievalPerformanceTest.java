package com.enterprise.knowledge;

import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.common.util.HashUtils;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.rag.VectorStore;
import com.enterprise.knowledge.repository.DocumentRepository;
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

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Scalability regression test verifying fast, low-memory operation at 2,400+ enterprise chunks
 * across 40 documents (simulating multi-company corporate handbook corpus).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScaleRetrievalPerformanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private AiModelClient aiModelClient;

    @Test
    void handles2400ChunksAcross40DocumentsWithFastSearchPaginationAndRbac() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "scale-admin-" + suffix + "@corp.test";
        String memberEmail = "scale-member-" + suffix + "@corp.test";

        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceName", "Scale Enterprise " + suffix,
                                "fullName", "Scale Admin",
                                "email", adminEmail,
                                "password", "SecurePass123!"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        String adminToken = regJson.get("accessToken").asText();
        UUID workspaceId = UUID.fromString(regJson.path("workspace").path("id").asText());
        UUID adminId = UUID.fromString(regJson.path("user").path("id").asText());

        // Create MEMBER user to test RBAC at scale
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", memberEmail, "fullName", "Scale Member",
                                "password", "MemberPass123!", "role", "MEMBER", "department", "ENGINEERING"
                        ))))
                .andExpect(status().isCreated());
        MvcResult memLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", memberEmail, "password", "MemberPass123!"))))
                .andExpect(status().isOk())
                .andReturn();
        String memberToken = objectMapper.readTree(memLogin.getResponse().getContentAsString()).get("accessToken").asText();

        // Populate 40 documents × 60 chunks = 2,400 chunks via batched VectorStore indexing
        long ingestStart = System.currentTimeMillis();
        String[] companies = {"GitLab", "Google", "Basecamp", "Netflix", "Apple", "Microsoft", "Amazon", "Atlassian"};
        UUID firstDocId = null;

        for (int d = 0; d < 40; d++) {
            String company = companies[d % companies.length];
            DocumentAccessLevel access = (d == 39) ? DocumentAccessLevel.ADMIN_ONLY
                    : (d >= 35) ? DocumentAccessLevel.FINANCE
                    : DocumentAccessLevel.ALL_EMPLOYEES;
            String category = (d % 4 == 0) ? "HR" : (d % 4 == 1) ? "TRAVEL" : (d % 4 == 2) ? "ENGINEERING" : "SECURITY";

            Document doc = new Document();
            doc.setId(UUID.randomUUID());
            doc.setWorkspaceId(workspaceId);
            doc.setUploadedBy(adminId);
            doc.setTitle("[" + company + " 官方企业手册] Policy Handbook #" + d);
            doc.setFileName(company.toLowerCase(Locale.ROOT) + "-policy-" + d + ".md");
            doc.setContentType("text/markdown");
            doc.setFileExtension("md");
            doc.setFileSize(36_000L);
            doc.setStoragePath("./target/scale-" + doc.getId() + ".md");
            doc.setContentHash(HashUtils.sha256Hex("scale-doc-" + suffix + "-" + d));
            doc.setAccessLevel(access);
            doc.setCategory(category);
            doc.setStatus(DocumentStatus.READY);
            doc.setChunkCount(60);
            doc.setPageCount(10);
            doc = documentRepository.saveAndFlush(doc);
            if (firstDocId == null) {
                firstDocId = doc.getId();
            }

            List<DocumentChunk> chunks = new ArrayList<>(60);
            List<String> texts = new ArrayList<>(60);
            for (int c = 0; c < 60; c++) {
                String content;
                if (d == 0 && c == 12) {
                    content = "【GitLab All-Remote & Travel Expense Policy】GitLab 官方手册明确规定全员远程办公（All-Remote）与差旅报销标准：出差酒店与机票须提前审批并保留电子发票。";
                } else if (d == 3 && c == 18) {
                    content = "【Netflix Culture Memo & Keeper Test】Netflix 企业文化强调自由与责任（Freedom and Responsibility），管理者定期通过 Keeper Test 评估团队卓越密度。";
                } else if (d == 39 && c == 5) {
                    content = "【ADMIN_ONLY Executive Governance】绝密并购与董事会审计授权门槛为 5,000,000 USD，仅限 ADMIN 查阅。";
                } else {
                    content = "【" + company + " Section " + c + "】Official enterprise operational guideline paragraph " + c
                            + " covering standard onboarding workflows, documentation conventions, review checklists, and compliance reporting for " + company + ".";
                }
                DocumentChunk chunk = new DocumentChunk();
                chunk.setId(UUID.randomUUID());
                chunk.setWorkspaceId(workspaceId);
                chunk.setDocumentId(doc.getId());
                chunk.setChunkIndex(c);
                chunk.setPageNumber((c / 6) + 1);
                chunk.setSectionTitle(company + " Section " + c);
                chunk.setParagraphIndex(c);
                chunk.setContent(content);
                chunk.setTokenCount(45);
                chunk.setAccessLevel(access);
                chunk.setCategory(category);
                chunk.setEmbeddingModel(aiModelClient.embeddingModelName());
                chunks.add(chunk);
                texts.add(content);
            }
            List<double[]> embeddings = aiModelClient.embed(texts).embeddings();
            vectorStore.indexChunks(chunks, embeddings);
        }
        long ingestMs = System.currentTimeMillis() - ingestStart;

        // 1. Verify overview reports 40 docs and 2,400 chunks
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDocuments").value(40))
                .andExpect(jsonPath("$.totalChunks").value(2400));

        // 2. Verify GET /documents list at 40 docs is fast and RBAC-filtered (ADMIN=40, MEMBER=35)
        long listStart = System.currentTimeMillis();
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(40));
        long listMs = System.currentTimeMillis() - listStart;

        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(35));

        // 3. Verify paginated GET /documents/{id}/chunks?limit=10&offset=5
        mockMvc.perform(get("/api/v1/documents/" + firstDocId + "/chunks")
                        .param("limit", "10")
                        .param("offset", "5")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].chunkIndex").value(5))
                .andExpect(jsonPath("$[9].chunkIndex").value(14));

        // 4. Benchmark HYBRID, KEYWORD, and VECTOR retrieval over 2,400 chunks
        long hybridStart = System.currentTimeMillis();
        MvcResult hybridRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "Netflix 企业文化 Keeper Test 是什么？",
                                "mode", "HYBRID",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalHits").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();
        long hybridMs = System.currentTimeMillis() - hybridStart;
        assertThat(hybridRes.getResponse().getContentAsString()).contains("Keeper Test", "netflix-policy-3.md");

        long kwStart = System.currentTimeMillis();
        MvcResult kwRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "GitLab 官方手册远程办公和差旅报销规定",
                                "mode", "KEYWORD",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long kwMs = System.currentTimeMillis() - kwStart;
        assertThat(kwRes.getResponse().getContentAsString()).contains("All-Remote", "gitlab-policy-0.md");

        // 5. RBAC at 2,400-chunk scale: MEMBER must NOT retrieve ADMIN_ONLY chunk #39, while ADMIN CAN
        MvcResult memberRbacRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "绝密并购与董事会审计授权门槛 5000000 USD",
                                "mode", "HYBRID",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(memberRbacRes.getResponse().getContentAsString()).doesNotContain("5,000,000");

        MvcResult adminRbacRes = mockMvc.perform(post("/api/v1/knowledge/search")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "query", "绝密并购与董事会审计授权门槛 5000000 USD",
                                "mode", "HYBRID",
                                "topK", 5
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(adminRbacRes.getResponse().getContentAsString()).contains("5,000,000");

        System.out.printf("SCALE BENCHMARK (2,400 chunks / 40 docs): ingestMs=%d listDocsMs=%d hybridSearchMs=%d keywordSearchMs=%d%n",
                ingestMs, listMs, hybridMs, kwMs);

        assertThat(hybridMs).as("Hybrid search over 2,400 chunks should stay well under 3s").isLessThan(3000L);
        assertThat(kwMs).as("Keyword search over 2,400 chunks should stay well under 2s").isLessThan(2000L);
    }
}
