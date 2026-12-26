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
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Opt-in Demo Workspace Seeder (enabled ONLY when APP_DEMO_SEED_ENABLED=true and demo passwords are set).
 * Idempotently creates:
 * 1. Global Platform Admin workspace (global-platform-admin) + GLOBAL_ADMIN account
 * 2. StarLink Tech demo workspace (starlink-tech-demo) + ADMIN/FINANCE/MEMBER accounts + 5 StarLink policies
 * 3. Independent tenant workspaces for the 11 external famous enterprises + idempotent live DB re-homing
 *    of any third-party handbooks currently in starlink-tech-demo (preserving pgvector embeddings!).
 */
@Component
public class DemoWorkspaceSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoWorkspaceSeeder.class);

    public static final String DEMO_WORKSPACE_SLUG = "starlink-tech-demo";
    public static final String GLOBAL_WORKSPACE_SLUG = "global-platform-admin";
    public static final String GLOBAL_WORKSPACE_NAME = "全球管理平台 (Global Admin)";

    public record EnterpriseTenantSpec(String slug, String name, String titlePrefix, String filenameToken) {}

    public static final List<EnterpriseTenantSpec> EXTERNAL_ENTERPRISE_TENANTS = List.of(
            new EnterpriseTenantSpec("gitlab-inc", "GitLab Inc.", "[GitLab]", "gitlab"),
            new EnterpriseTenantSpec("github-inc", "GitHub Inc.", "[GitHub]", "github"),
            new EnterpriseTenantSpec("microsoft-corp", "Microsoft Corporation", "[Microsoft]", "microsoft"),
            new EnterpriseTenantSpec("google-llc", "Google LLC", "[Google]", "google"),
            new EnterpriseTenantSpec("posthog-inc", "PostHog Inc.", "[PostHog]", "posthog"),
            new EnterpriseTenantSpec("basecamp-37signals", "Basecamp / 37signals", "[Basecamp]", "basecamp"),
            new EnterpriseTenantSpec("apple-inc", "Apple Inc.", "[Apple]", "apple"),
            new EnterpriseTenantSpec("atlassian-corp", "Atlassian Corporation", "[Atlassian]", "atlassian"),
            new EnterpriseTenantSpec("amazon-inc", "Amazon.com Inc.", "[Amazon]", "amazon"),
            new EnterpriseTenantSpec("netflix-inc", "Netflix Inc.", "[Netflix]", "netflix"),
            new EnterpriseTenantSpec("stripe-inc", "Stripe Inc.", "[Stripe]", "stripe")
    );

    private final AppProperties appProperties;
    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final DocumentService documentService;
    private final DocumentIngestionService ingestionService;
    private final TransactionTemplate transactionTemplate;

    public DemoWorkspaceSeeder(AppProperties appProperties,
                               WorkspaceRepository workspaceRepository,
                               UserRepository userRepository,
                               DocumentRepository documentRepository,
                               DocumentChunkRepository chunkRepository,
                               JdbcTemplate jdbcTemplate,
                               PasswordEncoder passwordEncoder,
                               DocumentService documentService,
                               DocumentIngestionService ingestionService,
                               TransactionTemplate transactionTemplate) {
        this.appProperties = appProperties;
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.documentService = documentService;
        this.ingestionService = ingestionService;
        this.transactionTemplate = transactionTemplate;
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
            String globalPwd = (demo.getGlobalAdminPassword() != null && !demo.getGlobalAdminPassword().isBlank())
                    ? demo.getGlobalAdminPassword()
                    : demo.getAdminPassword();
            seedGlobalAdminWorkspace(demo.getGlobalAdminEmail(), globalPwd);

            Workspace starlink = seedDemoWorkspace(
                    demo.getWorkspaceName(),
                    demo.getAdminEmail(), demo.getAdminPassword(),
                    demo.getFinanceEmail(), demo.getFinancePassword().isBlank() ? demo.getAdminPassword() : demo.getFinancePassword(),
                    demo.getMemberEmail(), demo.getMemberPassword().isBlank() ? demo.getAdminPassword() : demo.getMemberPassword(),
                    resolveDemoDocsDirectory(demo.getDocsDir())
            );

            // Ensure all 11 independent enterprise tenant workspaces exist & re-home any third-party docs cleanly
            int rehomed = rehomeThirdPartyEnterpriseDocs(starlink.getId());
            if (rehomed > 0) {
                log.info("Re-homed {} third-party enterprise documents out of '{}' into dedicated tenant workspaces",
                        rehomed, starlink.getSlug());
            }
        } catch (Exception ex) {
            log.error("Demo workspace seeding failed: {}", ex.getMessage(), ex);
        }
    }

    public Workspace seedGlobalAdminWorkspace(String globalAdminEmail, String globalAdminPassword) {
        Workspace globalWs = workspaceRepository.findBySlug(GLOBAL_WORKSPACE_SLUG).orElseGet(() -> {
            Workspace w = new Workspace();
            w.setName(GLOBAL_WORKSPACE_NAME);
            w.setSlug(GLOBAL_WORKSPACE_SLUG);
            w.setPlan("PLATFORM");
            return workspaceRepository.saveAndFlush(w);
        });
        ensureUser(globalWs.getId(), globalAdminEmail, globalAdminPassword, "全球管理员", UserRole.GLOBAL_ADMIN, Department.GENERAL);
        return globalWs;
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
            return workspaceRepository.saveAndFlush(w);
        });

        User admin = ensureUser(workspace.getId(), adminEmail, adminPassword, "星辰智联管理员", UserRole.ADMIN, Department.GENERAL);
        ensureUser(workspace.getId(), financeEmail, financePassword, "星辰智联财务专员", UserRole.MEMBER, Department.FINANCE);
        ensureUser(workspace.getId(), memberEmail, memberPassword, "星辰智联普通员工", UserRole.MEMBER, Department.ENGINEERING);

        if (docsDir != null && Files.isDirectory(docsDir)) {
            ingestPolicyDirectory(workspace.getId(), admin.getId(), docsDir);
        } else {
            log.warn("Demo docs directory not found: {}", docsDir);
        }
        return workspace;
    }

    /**
     * Idempotently ensures all 11 external enterprise tenant workspaces exist and atomically moves
     * any third-party handbooks currently stored inside starlinkWorkspaceId into their respective
     * independent enterprise tenant workspaces — preserving all existing embeddings (including native pgvector).
     * Uses TransactionTemplate explicitly so self-invocation from run() executes inside a real ACID transaction.
     */
    public int rehomeThirdPartyEnterpriseDocs(UUID starlinkWorkspaceId) {
        Integer moved = transactionTemplate.execute(status -> {
            Map<String, Workspace> tenantBySlug = new LinkedHashMap<>();
            for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
                Workspace ws = workspaceRepository.findBySlug(spec.slug()).orElseGet(() -> {
                    Workspace created = new Workspace();
                    created.setName(spec.name());
                    created.setSlug(spec.slug());
                    created.setPlan("ENTERPRISE");
                    return workspaceRepository.saveAndFlush(created);
                });
                tenantBySlug.put(spec.slug(), ws);
            }

            List<Document> docsInStarlink = documentRepository.findByWorkspaceIdOrderByCreatedAtDesc(starlinkWorkspaceId);
            int movedCount = 0;

            for (Document doc : docsInStarlink) {
                EnterpriseTenantSpec matched = matchExternalEnterprise(doc.getTitle(), doc.getFileName());
                if (matched == null) {
                    continue;
                }
                Workspace targetWs = tenantBySlug.get(matched.slug());
                if (targetWs == null || targetWs.getId().equals(starlinkWorkspaceId)) {
                    continue;
                }

                // Guard against unique constraint (workspace_id, content_hash) if target already holds an identical copy
                Optional<Document> existingInTarget = documentRepository.findByWorkspaceIdAndContentHash(
                        targetWs.getId(), doc.getContentHash());
                if (existingInTarget.isPresent()) {
                    chunkRepository.deleteByWorkspaceIdAndDocumentId(starlinkWorkspaceId, doc.getId());
                    documentRepository.delete(doc);
                    log.info("Removed duplicate '{}' from starlink-tech-demo (already exists in '{}')",
                            doc.getFileName(), targetWs.getSlug());
                    continue;
                }

                // Atomically update workspace_id on both documents and document_chunks via JDBC so pgvector
                // embedding_vector and embedding_json remain 100% intact with zero re-embedding!
                int docUpdated = jdbcTemplate.update(
                        "UPDATE documents SET workspace_id = ? WHERE id = ? AND workspace_id = ?",
                        targetWs.getId(), doc.getId(), starlinkWorkspaceId);
                int chunksUpdated = jdbcTemplate.update(
                        "UPDATE document_chunks SET workspace_id = ? WHERE document_id = ? AND workspace_id = ?",
                        targetWs.getId(), doc.getId(), starlinkWorkspaceId);
                if (docUpdated > 0) {
                    movedCount++;
                    log.info("Re-homed document '{}' ({} chunks) from '{}' -> '{}'",
                            doc.getFileName(), chunksUpdated, DEMO_WORKSPACE_SLUG, targetWs.getSlug());
                }
            }
            return movedCount;
        });
        return moved != null ? moved : 0;
    }

    public EnterpriseTenantSpec matchExternalEnterprise(String title, String fileName) {
        String safeTitle = title == null ? "" : title.trim();
        String lowerTitle = safeTitle.toLowerCase(Locale.ROOT);
        String lowerFile = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);

        for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
            if (lowerTitle.startsWith(spec.titlePrefix().toLowerCase(Locale.ROOT))
                    || lowerTitle.contains(spec.titlePrefix().toLowerCase(Locale.ROOT))) {
                return spec;
            }
        }
        // Fallback match on filename pattern like "01-gitlab-..." .. "48-stripe-..."
        for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
            if (lowerFile.matches("^\\d{2}-" + spec.filenameToken() + ".*")
                    || lowerFile.startsWith(spec.filenameToken() + "-")) {
                return spec;
            }
        }
        return null;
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
