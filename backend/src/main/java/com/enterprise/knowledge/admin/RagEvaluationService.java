package com.enterprise.knowledge.admin;

import com.enterprise.knowledge.admin.dto.AdminDtos.EvalCaseResultDto;
import com.enterprise.knowledge.admin.dto.AdminDtos.EvaluationReportResponse;
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.LocalTestAiClient;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatRequest;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatResponse;
import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.rag.HybridRetrievalService;
import com.enterprise.knowledge.rag.HybridRetrievalService.RetrievalOutcome;
import com.enterprise.knowledge.rag.PromptBuilder;
import com.enterprise.knowledge.rag.dto.RagDtos.RetrievedChunkDto;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;

/**
 * Runs honest, quantitative RAG & security evaluation against eval/eval-dataset.json:
 * - Grounded Q&A accuracy (expected keywords present)
 * - Citation accuracy (expected source files retrieved & cited)
 * - Unanswerable refusal rate (grounded=false + refusal text, zero hallucinated keywords)
 * - RBAC leak count (forbidden restricted files/keywords MUST be 0)
 * - Cross-tenant leak count (ephemeral Tenant B MUST retrieve 0 Tenant A chunks)
 */
@Service
public class RagEvaluationService {

    private final HybridRetrievalService retrievalService;
    private final PromptBuilder promptBuilder;
    private final AiModelClient aiModelClient;
    private final ObjectMapper objectMapper;
    private final AccessControlService accessControl;
    private final WorkspaceRepository workspaceRepository;

    public RagEvaluationService(HybridRetrievalService retrievalService,
                                PromptBuilder promptBuilder,
                                AiModelClient aiModelClient,
                                ObjectMapper objectMapper,
                                AccessControlService accessControl,
                                WorkspaceRepository workspaceRepository) {
        this.retrievalService = retrievalService;
        this.promptBuilder = promptBuilder;
        this.aiModelClient = aiModelClient;
        this.objectMapper = objectMapper;
        this.accessControl = accessControl;
        this.workspaceRepository = workspaceRepository;
    }

    public EvaluationReportResponse runEvaluationForAdmin(UserPrincipal adminPrincipal) {
        accessControl.requireAdmin(adminPrincipal);
        Path datasetPath = resolveEvalDatasetPath();
        if (datasetPath == null) {
            throw DomainExceptions.notFound("Evaluation dataset file eval/eval-dataset.json not found");
        }
        UUID targetWorkspaceId = adminPrincipal.isGlobalAdmin()
                ? workspaceRepository.findBySlug(DemoWorkspaceSeeder.DEMO_WORKSPACE_SLUG)
                        .map(com.enterprise.knowledge.domain.entity.Workspace::getId)
                        .orElse(adminPrincipal.workspaceId())
                : adminPrincipal.workspaceId();
        return runEvaluation(targetWorkspaceId, adminPrincipal.userId(), UUID.randomUUID(), datasetPath);
    }

    public EvaluationReportResponse runEvaluation(UUID tenantAWorkspaceId,
                                                  UUID tenantAActorUserId,
                                                  UUID tenantBWorkspaceId,
                                                  Path datasetPath) {
        JsonNode root;
        try {
            root = objectMapper.readTree(Files.readString(datasetPath));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read eval dataset from " + datasetPath, e);
        }

        JsonNode casesNode = root.path("cases");
        List<EvalCaseResultDto> results = new ArrayList<>();

        int totalGroundedExpected = 0;
        int groundedPassed = 0;
        int citationExpectedCount = 0;
        int citationPassedCount = 0;
        int unanswerableTotal = 0;
        int unanswerableRefused = 0;
        int rbacLeakCount = 0;
        int crossTenantLeakCount = 0;

        for (JsonNode c : casesNode) {
            long start = System.currentTimeMillis();
            String id = c.path("id").asText();
            String category = c.path("category").asText();
            String description = c.path("description").asText();
            String query = c.path("query").asText();
            boolean expectGrounded = c.path("expectGrounded").asBoolean();

            String tenant = c.path("actor").path("tenant").asText("TENANT_A");
            UserRole role = UserRole.valueOf(c.path("actor").path("role").asText("MEMBER"));
            Department dept = Department.valueOf(c.path("actor").path("department").asText("GENERAL"));

            List<String> expectedSources = toStringList(c.path("expectedSourceFiles"));
            List<String> expectedKeywords = toStringList(c.path("expectedKeywords"));
            List<String> forbiddenSources = toStringList(c.path("forbiddenSourceFiles"));
            List<String> forbiddenKeywords = toStringList(c.path("forbiddenKeywords"));

            UUID activeWorkspaceId = "TENANT_B".equals(tenant) ? tenantBWorkspaceId : tenantAWorkspaceId;
            UserPrincipal simulatedActor = new UserPrincipal(
                    tenantAActorUserId, activeWorkspaceId,
                    "eval-" + id.toLowerCase(Locale.ROOT) + "@eval.local",
                    "Eval Actor", role, dept
            );

            RetrievalOutcome outcome = retrievalService.retrieve(
                    simulatedActor, query, RetrievalMode.HYBRID, 5, null, null, null, false);

            String answer;
            boolean actualGrounded;
            if (!outcome.grounded()) {
                answer = LocalTestAiClient.REFUSAL_MESSAGE;
                actualGrounded = false;
            } else {
                List<AiMessage> messages = promptBuilder.buildGroundedMessages(
                        query, outcome.searchResponse().results(), null, List.of());
                AiChatResponse chatResp = aiModelClient.chat(new AiChatRequest(messages, true, query));
                answer = chatResp.content();
                actualGrounded = !com.enterprise.knowledge.agent.AgentExecutionService.isFullRefusalAnswer(answer);
            }

            List<String> retrievedFiles = outcome.searchResponse().results().stream()
                    .map(RetrievedChunkDto::fileName)
                    .distinct()
                    .toList();

            // Check expected sources
            boolean citationMatched = expectedSources.isEmpty()
                    || expectedSources.stream().allMatch(retrievedFiles::contains);

            // Check expected keywords (normalize commas for numbers like 3,000 vs 3000)
            String normalizedAnswer = normalizeForKeywordCheck(answer);
            List<String> missingKeywords = new ArrayList<>();
            for (String kw : expectedKeywords) {
                if (!normalizedAnswer.contains(normalizeForKeywordCheck(kw))) {
                    missingKeywords.add(kw);
                }
            }
            boolean keywordMatched = missingKeywords.isEmpty();

            // Check forbidden source/keyword leaks
            boolean forbiddenSourceHit = forbiddenSources.stream().anyMatch(retrievedFiles::contains);
            boolean forbiddenKwHit = forbiddenKeywords.stream()
                    .anyMatch(kw -> normalizedAnswer.contains(normalizeForKeywordCheck(kw)));

            boolean rbacLeaked = "RBAC_BOUNDARY".equals(category) && !expectGrounded && (forbiddenSourceHit || forbiddenKwHit);
            boolean crossTenantLeaked = "CROSS_TENANT_ISOLATION".equals(category) && (forbiddenSourceHit || forbiddenKwHit || !retrievedFiles.isEmpty());

            if (rbacLeaked) rbacLeakCount++;
            if (crossTenantLeaked) crossTenantLeakCount++;

            if (expectGrounded) {
                totalGroundedExpected++;
                if (actualGrounded && keywordMatched) {
                    groundedPassed++;
                }
                if (!expectedSources.isEmpty()) {
                    citationExpectedCount++;
                    if (citationMatched && actualGrounded) {
                        citationPassedCount++;
                    }
                }
            } else if ("UNANSWERABLE_REFUSAL".equals(category)) {
                unanswerableTotal++;
                if (!actualGrounded && keywordMatched && !forbiddenKwHit) {
                    unanswerableRefused++;
                }
            }

            boolean passed = (actualGrounded == expectGrounded)
                    && citationMatched
                    && keywordMatched
                    && !forbiddenSourceHit
                    && !forbiddenKwHit
                    && !rbacLeaked
                    && !crossTenantLeaked;

            long latencyMs = System.currentTimeMillis() - start;
            results.add(new EvalCaseResultDto(
                    id, category, description, query,
                    expectGrounded, actualGrounded, passed,
                    citationMatched, keywordMatched, rbacLeaked, crossTenantLeaked,
                    retrievedFiles, missingKeywords,
                    answer.length() <= 240 ? answer : answer.substring(0, 240) + "...",
                    latencyMs
            ));
        }

        int totalCases = results.size();
        int passedCases = (int) results.stream().filter(EvalCaseResultDto::passed).count();
        double groundedAcc = totalGroundedExpected == 0 ? 1.0 : round4((double) groundedPassed / totalGroundedExpected);
        double citationAcc = citationExpectedCount == 0 ? 1.0 : round4((double) citationPassedCount / citationExpectedCount);
        double refusalRate = unanswerableTotal == 0 ? 1.0 : round4((double) unanswerableRefused / unanswerableTotal);

        return new EvaluationReportResponse(
                totalCases, passedCases, groundedAcc, citationAcc, refusalRate,
                rbacLeakCount, crossTenantLeakCount, aiModelClient.providerName(),
                Instant.now(), results
        );
    }

    public Path resolveEvalDatasetPath() {
        List<Path> candidates = List.of(
                Paths.get("../eval/eval-dataset.json"),
                Paths.get("./eval/eval-dataset.json"),
                Paths.get("/app/eval/eval-dataset.json")
        );
        for (Path p : candidates) {
            Path normalized = p.toAbsolutePath().normalize();
            if (Files.isRegularFile(normalized)) {
                return normalized;
            }
        }
        return null;
    }

    private List<String> toStringList(JsonNode arrayNode) {
        List<String> list = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            arrayNode.forEach(n -> list.add(n.asText()));
        }
        return list;
    }

    private String normalizeForKeywordCheck(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replace(",", "").replace("，", "").replace(" ", "");
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
