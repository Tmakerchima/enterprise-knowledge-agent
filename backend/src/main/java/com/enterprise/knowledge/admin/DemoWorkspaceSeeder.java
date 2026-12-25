package com.enterprise.knowledge.admin;

import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.document.DocumentIngestionService;
import com.enterprise.knowledge.document.DocumentService;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Opt-in Demo Workspace Seeder (enabled ONLY when APP_DEMO_SEED_ENABLED=true and demo passwords are set).
 * Idempotently creates StarLink Tech demo workspace, ADMIN/FINANCE/MEMBER users, and ingests demo-docs/*.md.
 */
@Component
public class DemoWorkspaceSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoWorkspaceSeeder.class);
    public static final String DEMO_WORKSPACE_SLUG = "starlink-tech-demo";

    private final AppProperties appProperties;
    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DocumentService documentService;
    private final DocumentIngestionService ingestionService;

    public DemoWorkspaceSeeder(AppProperties appProperties,
                               WorkspaceRepository workspaceRepository,
                               UserRepository userRepository,
                               PasswordEncoder passwordEncoder,
                               DocumentService documentService,
                               DocumentIngestionService ingestionService) {
        this.appProperties = appProperties;
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.documentService = documentService;
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Demo demo = appProperties.getDemo();
        if (!demo.isSeedEnabled()) {
            return;
        }
        if (demo.getAdminPassword() == null || demo.getAdminPassword().isBlank()) {
            log.warn("APP_DEMO_SEED_ENABLED=true but DEMO_ADMIN_PASSWORD is empty; skipping demo seeding.");
            return;
        }
        try {
            seedDemoWorkspace(
                    demo.getWorkspaceName(),
                    demo.getAdminEmail(), demo.getAdminPassword(),
                    demo.getFinanceEmail(), demo.getFinancePassword().isBlank() ? demo.getAdminPassword() : demo.getFinancePassword(),
                    demo.getMemberEmail(), demo.getMemberPassword().isBlank() ? demo.getAdminPassword() : demo.getMemberPassword(),
                    resolveDemoDocsDirectory(demo.getDocsDir())
            );
        } catch (Exception ex) {
            log.error("Demo workspace seeding failed: {}", ex.getMessage(), ex);
        }
    }

    public Workspace seedDemoWorkspace(String workspaceName,
                                       String adminEmail, String adminPassword,
                                       String financeEmail, String financePassword,
                                       String memberEmail, String memberPassword,
                                       Path docsDir) throws IOException {
        Workspace workspace = workspaceRepository.findBySlug(DEMO_WORKSPACE_SLUG).orElseGet(() -> {
            Workspace w = new Workspace();
            w.setName(workspaceName);
            w.setSlug(DEMO_WORKSPACE_SLUG);
            w.setPlan("ENTERPRISE");
            return workspaceRepository.save(w);
        });

        User admin = ensureUser(workspace.getId(), adminEmail, adminPassword, "演示管理员", UserRole.ADMIN, Department.GENERAL);
        ensureUser(workspace.getId(), financeEmail, financePassword, "演示财务专员", UserRole.MEMBER, Department.FINANCE);
        ensureUser(workspace.getId(), memberEmail, memberPassword, "演示普通员工", UserRole.MEMBER, Department.ENGINEERING);

        if (docsDir != null && Files.isDirectory(docsDir)) {
            ingestPolicyDirectory(workspace.getId(), admin.getId(), docsDir);
        } else {
            log.warn("Demo docs directory not found: {}", docsDir);
        }
        return workspace;
    }

    public void ingestPolicyDirectory(UUID workspaceId, UUID uploaderId, Path docsDir) throws IOException {
        List<Path> files;
        try (var stream = Files.list(docsDir)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".pdf") || name.endsWith(".docx");
                    })
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
        for (Path file : files) {
            byte[] bytes = Files.readAllBytes(file);
            String fileName = file.getFileName().toString();
            String text = new String(bytes, StandardCharsets.UTF_8);
            String title = extractMarkdownTitle(text, fileName);
            DocumentAccessLevel accessLevel = inferAccessLevel(fileName, text);
            String category = inferCategory(fileName);

            Document doc = documentService.createAndIngestSynchronously(
                    workspaceId, uploaderId, fileName, title, accessLevel, category, bytes);
            if (doc.getStatus() != DocumentStatus.READY) {
                ingestionService.ingestNow(doc.getId(), workspaceId, uploaderId);
            }
        }
        log.info("Demo workspace {} seeded with {} policy documents from {}", workspaceId, files.size(), docsDir);
    }

    public Path resolveDemoDocsDirectory(String configuredDir) {
        List<Path> candidates = List.of(
                Paths.get(configuredDir == null ? "../demo-docs" : configuredDir),
                Paths.get("./demo-docs"),
                Paths.get("../demo-docs"),
                Paths.get("/app/demo-docs")
        );
        for (Path candidate : candidates) {
            Path normalized = candidate.toAbsolutePath().normalize();
            if (Files.isDirectory(normalized)) {
                return normalized;
            }
        }
        return null;
    }

    private User ensureUser(UUID workspaceId, String email, String rawPassword, String fullName, UserRole role, Department dept) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return userRepository.findByEmailIgnoreCase(normalized).orElseGet(() -> {
            User u = new User();
            u.setWorkspaceId(workspaceId);
            u.setEmail(normalized);
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            u.setFullName(fullName);
            u.setRole(role);
            u.setDepartment(dept);
            u.setActive(true);
            return userRepository.save(u);
        });
    }

    private String extractMarkdownTitle(String text, String fallbackName) {
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ")) {
                return trimmed.substring(2).trim();
            }
        }
        return fallbackName;
    }

    private DocumentAccessLevel inferAccessLevel(String fileName, String text) {
        String[] lines = text.split("\\r?\\n");
        int headerLimit = Math.min(lines.length, 10);
        for (int i = 0; i < headerLimit; i++) {
            String line = lines[i];
            if (line.contains("访问权限")) {
                if (line.contains("ADMIN_ONLY")) return DocumentAccessLevel.ADMIN_ONLY;
                if (line.contains("FINANCE")) return DocumentAccessLevel.FINANCE;
                if (line.contains("ALL_EMPLOYEES")) return DocumentAccessLevel.ALL_EMPLOYEES;
            }
        }
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (lowerName.contains("contract")) {
            return DocumentAccessLevel.ADMIN_ONLY;
        }
        if (lowerName.contains("finance")) {
            return DocumentAccessLevel.FINANCE;
        }
        return DocumentAccessLevel.ALL_EMPLOYEES;
    }

    private String inferCategory(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.contains("employee") || lower.contains("handbook")) return "HR";
        if (lower.contains("travel")) return "TRAVEL";
        if (lower.contains("finance")) return "FINANCE";
        if (lower.contains("aftersales") || lower.contains("product")) return "SUPPORT";
        if (lower.contains("contract")) return "LEGAL";
        return "GENERAL";
    }
}
