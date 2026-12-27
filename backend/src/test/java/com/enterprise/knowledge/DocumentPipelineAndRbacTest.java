package com.enterprise.knowledge;

import com.enterprise.knowledge.document.DocumentIngestionService;
import com.enterprise.knowledge.document.parser.DocxDocumentParser;
import com.enterprise.knowledge.document.parser.MarkdownTextDocumentParser;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.PdfDocumentParser;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DocumentPipelineAndRbacTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PdfDocumentParser pdfParser;

    @Autowired
    private DocxDocumentParser docxParser;

    @Autowired
    private MarkdownTextDocumentParser markdownParser;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void parsersExtractPdfPageNumbersDocxTablesAndMarkdownSections() throws Exception {
        // 1. Multi-page PDF via PDFBox
        byte[] pdfBytes;
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int p = 1; p <= 2; p++) {
                PDPage page = new PDPage();
                pdf.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(pdf, page)) {
                    cs.beginText();
                    cs.setFont(font, 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText("Enterprise Policy Page " + p + " Standard Limit " + (p * 500) + " CNY.");
                    cs.endText();
                }
            }
            pdf.save(out);
            pdfBytes = out.toByteArray();
        }
        ParsedDocument parsedPdf = pdfParser.parse(pdfBytes, "policy.pdf");
        assertThat(parsedPdf.pageCount()).isEqualTo(2);
        assertThat(parsedPdf.sections()).anyMatch(s -> s.pageNumber() == 1 && s.content().contains("500 CNY"));
        assertThat(parsedPdf.sections()).anyMatch(s -> s.pageNumber() == 2 && s.content().contains("1000 CNY"));

        // 2. DOCX with heading, paragraph, and table via Apache POI
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph heading = doc.createParagraph();
            heading.setStyle("Heading1");
            heading.createRun().setText("2.1 Travel Lodging");

            XWPFParagraph body = doc.createParagraph();
            body.createRun().setText("Tier 1 city hotel cap is 650 CNY per night.");

            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("City Tier");
            table.getRow(0).getCell(1).setText("Limit");
            table.getRow(1).getCell(0).setText("Tier 1");
            table.getRow(1).getCell(1).setText("650 CNY");

            doc.write(out);
            docxBytes = out.toByteArray();
        }
        ParsedDocument parsedDocx = docxParser.parse(docxBytes, "travel.docx");
        assertThat(parsedDocx.sections()).anyMatch(s -> s.content().contains("650 CNY") && s.sectionTitle().contains("Travel Lodging"));
        assertThat(parsedDocx.sections()).anyMatch(s -> s.content().contains("| Tier 1 | 650 CNY |"));

        // 3. Markdown preserving headings
        String md = "# HR Handbook\n\n## Annual Leave\nEmployees receive 8 days annual leave.\n\n## Sick Leave\n1 paid sick day per month.";
        ParsedDocument parsedMd = markdownParser.parse(md.getBytes(StandardCharsets.UTF_8), "handbook.md");
        assertThat(parsedMd.sections()).anyMatch(s -> "Annual Leave".equals(s.sectionTitle()) && s.content().contains("8 days"));
        assertThat(parsedMd.sections()).anyMatch(s -> "Sick Leave".equals(s.sectionTitle()) && s.content().contains("1 paid sick day"));
    }

    @Test
    void uploadDeduplicationIdempotencyUnsupportedTypeAndRbacEnforcement() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminToken = registerWorkspace("RBAC Corp " + suffix, "admin-" + suffix + "@rbac.test");
        String financeToken = createAndLoginUser(adminToken, "fin-" + suffix + "@rbac.test", "MEMBER", "FINANCE");
        String engToken = createAndLoginUser(adminToken, "eng-" + suffix + "@rbac.test", "MEMBER", "ENGINEERING");

        // Unsupported file extension rejected
        MockMultipartFile exeFile = new MockMultipartFile("file", "malware.exe", "application/octet-stream", "MZ".getBytes());
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(exeFile)
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"));

        // Upload 3 docs with different access levels
        String publicId = uploadAndWaitReady(adminToken, "public.md", "# 员工手册\n标准工作时间 09:30 至 18:30。", "ALL_EMPLOYEES", "HR", "idem-pub-" + suffix);
        String financeId = uploadAndWaitReady(adminToken, "finance.md", "# 财务规范\n单笔超过20000元需CEO终审，每月10日和25日打款。", "FINANCE", "FINANCE", null);
        String adminOnlyId = uploadAndWaitReady(adminToken, "contract.md", "# 合同规范\n保密违约金最低50万元或合同总额20%。", "ADMIN_ONLY", "LEGAL", null);

        // Idempotency replay with same key & payload returns cached response
        MockMultipartFile samePub = new MockMultipartFile("file", "public.md", "text/markdown",
                "# 员工手册\n标准工作时间 09:30 至 18:30。".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(samePub)
                        .param("title", "public")
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("category", "HR")
                        .header("Idempotency-Key", "idem-pub-" + suffix)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.id").value(publicId));

        // SHA-256 content deduplication (different key, identical content) returns 200 deduplicated=true
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(samePub)
                        .param("title", "public-copy")
                        .param("accessLevel", "ALL_EMPLOYEES")
                        .param("category", "HR")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deduplicated").value(true))
                .andExpect(jsonPath("$.id").value(publicId));

        // RBAC List counts: ADMIN=3, FINANCE=2, ENGINEERING=1
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + financeToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/v1/documents").header("Authorization", "Bearer " + engToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));

        // ENGINEERING MEMBER blocked from FINANCE and ADMIN_ONLY docs & chunks
        mockMvc.perform(get("/api/v1/documents/" + financeId).header("Authorization", "Bearer " + engToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/documents/" + adminOnlyId + "/chunks").header("Authorization", "Bearer " + engToken))
                .andExpect(status().isForbidden());

        // FINANCE MEMBER can access FINANCE chunks, blocked from ADMIN_ONLY chunks
        mockMvc.perform(get("/api/v1/documents/" + financeId + "/chunks").header("Authorization", "Bearer " + financeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").isNotEmpty());
        mockMvc.perform(get("/api/v1/documents/" + adminOnlyId + "/chunks").header("Authorization", "Bearer " + financeToken))
                .andExpect(status().isForbidden());

        // Retry & Delete work for ADMIN
        mockMvc.perform(post("/api/v1/documents/" + publicId + "/retry").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted());
        waitUntilReady(adminToken, publicId);

        mockMvc.perform(delete("/api/v1/documents/" + adminOnlyId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/documents/" + adminOnlyId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void retrySucceedsViaChunkAndDemoFallbacksWhenUploadDiskFileIsDeleted() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminToken = registerWorkspace("Retry Fallback Corp " + suffix, "admin-" + suffix + "@retry.test");

        // 1. Custom uploaded doc: delete physical disk file, keep DB chunks -> retry rebuilds cleanly from DB chunks
        String customId = uploadAndWaitReady(
                adminToken,
                "ephemeral-custom-" + suffix + ".md",
                "# 福利测试规范\n## 下午茶福利\n每周三下午 15:30 供应免费下午茶，每人预算 35 元。",
                "ALL_EMPLOYEES",
                "HR",
                null
        );
        Document customDoc = documentRepository.findById(UUID.fromString(customId)).orElseThrow();
        Files.deleteIfExists(Paths.get(customDoc.getStoragePath()));
        assertThat(Files.exists(Paths.get(customDoc.getStoragePath()))).isFalse();

        mockMvc.perform(post("/api/v1/documents/" + customId + "/retry").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted());
        waitUntilReady(adminToken, customId);

        MvcResult chunksAfterChunkFallback = mockMvc.perform(get("/api/v1/documents/" + customId + "/chunks")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rebuiltChunks = objectMapper.readTree(chunksAfterChunkFallback.getResponse().getContentAsString());
        assertThat(rebuiltChunks.size()).isGreaterThanOrEqualTo(1);
        assertThat(rebuiltChunks.get(0).path("content").asText())
                .contains("35 元")
                .doesNotContain("【下午茶福利】\n【下午茶福利】");

        // 2. Built-in demo filename: delete BOTH physical upload file AND existing DB chunks -> retry heals from ../demo-docs!
        String demoId = uploadAndWaitReady(
                adminToken,
                "04-product-aftersales-policy.md",
                "# 临时占位正文\n临时内容将被内置示范文档恢复。",
                "ALL_EMPLOYEES",
                "SUPPORT",
                null
        );
        Document demoDoc = documentRepository.findById(UUID.fromString(demoId)).orElseThrow();
        Files.deleteIfExists(Paths.get(demoDoc.getStoragePath()));
        transactionTemplate.executeWithoutResult(tx ->
                chunkRepository.deleteByWorkspaceIdAndDocumentId(demoDoc.getWorkspaceId(), demoDoc.getId()));

        mockMvc.perform(post("/api/v1/documents/" + demoId + "/retry").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted());
        waitUntilReady(adminToken, demoId);

        MvcResult demoChunksRes = mockMvc.perform(get("/api/v1/documents/" + demoId + "/chunks")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(demoChunksRes.getResponse().getContentAsString()).contains("SLA");

        // 3. Non-demo doc with BOTH physical upload file AND DB chunks missing -> friendly Chinese error (no raw disk path!)
        transactionTemplate.executeWithoutResult(tx ->
                chunkRepository.deleteByWorkspaceIdAndDocumentId(customDoc.getWorkspaceId(), customDoc.getId()));

        mockMvc.perform(post("/api/v1/documents/" + customId + "/retry").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted());

        String finalStatus = null;
        String finalError = null;
        for (int i = 0; i < 40; i++) {
            MvcResult poll = mockMvc.perform(get("/api/v1/documents/" + customId).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode docNode = objectMapper.readTree(poll.getResponse().getContentAsString());
            finalStatus = docNode.path("status").asText();
            finalError = docNode.path("errorMessage").asText();
            if ("FAILED".equals(finalStatus)) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(finalStatus).isEqualTo("FAILED");
        assertThat(finalError).isEqualTo(DocumentIngestionService.EPHEMERAL_DISK_MISSING_MESSAGE);
        assertThat(finalError).doesNotContain("/app/uploads", "\\uploads\\");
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

    private String createAndLoginUser(String adminToken, String email, String role, String dept) throws Exception {
        mockMvc.perform(post("/api/v1/workspace/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email, "fullName", role + " User", "password", "MemberPass123!",
                                "role", role, "department", dept
                        ))))
                .andExpect(status().isCreated());
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "MemberPass123!"))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String uploadAndWaitReady(String token, String filename, String content, String accessLevel, String category, String idemKey) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", filename, "text/markdown", content.getBytes(StandardCharsets.UTF_8));
        var req = multipart("/api/v1/documents/upload")
                .file(file)
                .param("title", filename.replace(".md", ""))
                .param("accessLevel", accessLevel)
                .param("category", category)
                .header("Authorization", "Bearer " + token);
        if (idemKey != null) {
            req.header("Idempotency-Key", idemKey);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().isAccepted()).andReturn();
        String id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
        waitUntilReady(token, id);
        return id;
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
        throw new AssertionError("Document did not reach READY: " + docId);
    }
}
