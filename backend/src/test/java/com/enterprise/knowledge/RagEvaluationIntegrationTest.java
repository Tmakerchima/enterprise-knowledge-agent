package com.enterprise.knowledge;

import com.enterprise.knowledge.admin.DemoWorkspaceSeeder;
import com.enterprise.knowledge.admin.RagEvaluationService;
import com.enterprise.knowledge.admin.dto.AdminDtos.EvalCaseResultDto;
import com.enterprise.knowledge.admin.dto.AdminDtos.EvaluationReportResponse;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class RagEvaluationIntegrationTest {

    @Autowired
    private DemoWorkspaceSeeder demoWorkspaceSeeder;

    @Autowired
    private RagEvaluationService evaluationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void full18CaseEnterpriseRagAndSecurityEvaluationPassesHonestBenchmarks() throws Exception {
        Path docsDir = demoWorkspaceSeeder.resolveDemoDocsDirectory("../demo-docs");
        assertThat(docsDir).as("demo-docs directory must exist").isNotNull();
        Path evalDataset = evaluationService.resolveEvalDatasetPath();
        assertThat(evalDataset).as("eval-dataset.json must exist").isNotNull();

        // Seed Tenant A with all 5 real enterprise policy docs
        Workspace tenantA = demoWorkspaceSeeder.seedDemoWorkspace(
                "星辰智联科技有限公司（评测租户A）",
                "eval-admin-a@starlinktech.demo", "EvalAdmin2026!",
                "eval-finance-a@starlinktech.demo", "EvalFinance2026!",
                "eval-member-a@starlinktech.demo", "EvalMember2026!",
                docsDir
        );
        User adminA = userRepository.findByEmailIgnoreCase("eval-admin-a@starlinktech.demo").orElseThrow();

        // Create completely separate Tenant B with zero Tenant A docs
        Workspace tenantB = new Workspace();
        tenantB.setName("隔离评测租户B");
        tenantB.setSlug("eval-tenant-b-" + UUID.randomUUID().toString().substring(0, 6));
        tenantB.setPlan("ENTERPRISE");
        tenantB = workspaceRepository.save(tenantB);

        EvaluationReportResponse report = evaluationService.runEvaluation(
                tenantA.getId(), adminA.getId(), tenantB.getId(), evalDataset);

        // Write honest machine-readable evaluation artifact to target/eval-report.json
        Path outPath = Paths.get("target/eval-report.json");
        Files.createDirectories(outPath.getParent());
        ObjectMapper pretty = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
        Files.writeString(outPath, pretty.writeValueAsString(report));

        // Print summary for Maven Surefire logs
        System.out.printf("RAG EVAL SUMMARY: passed=%d/%d groundedAcc=%.4f citationAcc=%.4f refusalRate=%.4f rbacLeaks=%d crossTenantLeaks=%d provider=%s%n",
                report.passedCases(), report.totalCases(),
                report.groundedAccuracy(), report.citationAccuracy(), report.unanswerableRefusalRate(),
                report.rbacLeakCount(), report.crossTenantLeakCount(), report.aiProvider());

        for (EvalCaseResultDto r : report.results()) {
            if (!r.passed()) {
                System.out.printf("  FAIL [%s] %s | expectGrounded=%s actualGrounded=%s | files=%s | missingKw=%s | rbacLeak=%s tenantLeak=%s%n",
                        r.id(), r.description(), r.expectGrounded(), r.actualGrounded(),
                        r.retrievedFiles(), r.missingKeywords(), r.rbacLeaked(), r.crossTenantLeaked());
            }
        }

        // Strict non-negotiable enterprise security & quality assertions
        assertThat(report.totalCases()).isEqualTo(18);
        assertThat(report.rbacLeakCount()).as("ZERO RBAC leaks allowed").isZero();
        assertThat(report.crossTenantLeakCount()).as("ZERO cross-tenant leaks allowed").isZero();
        assertThat(report.unanswerableRefusalRate()).as("100% refusal on unanswerable queries").isEqualTo(1.0);
        assertThat(report.citationAccuracy()).as("100% expected source document citation accuracy").isEqualTo(1.0);
        assertThat(report.groundedAccuracy()).as("High grounded answer accuracy").isGreaterThanOrEqualTo(0.90);
        assertThat(report.passedCases()).isEqualTo(18);
    }
}
