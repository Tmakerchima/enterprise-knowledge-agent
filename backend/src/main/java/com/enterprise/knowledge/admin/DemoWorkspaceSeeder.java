// 声明这个文件属于管理后台与演示数据初始化模块
package com.enterprise.knowledge.admin;

// 引入配置、文档入库服务、实体、仓库、日志工具、数据库执行器和文件工具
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
// 样板间装修队长：程序启动时自动搭建演示公司、演示账号并整理知名企业资料库
@Component
public class DemoWorkspaceSeeder implements ApplicationRunner {

    // 用来在后台控制台打印施工进度的日记本
    private static final Logger log = LoggerFactory.getLogger(DemoWorkspaceSeeder.class);

    // 演示企业“星辰智联”的固定网址代号
    public static final String DEMO_WORKSPACE_SLUG = "starlink-tech-demo";
    // 全站超级管理员所属平台房间的固定代号
    public static final String GLOBAL_WORKSPACE_SLUG = "global-platform-admin";
    // 全站超级管理员所属平台房间的展示名称
    public static final String GLOBAL_WORKSPACE_NAME = "全球管理平台 (Global Admin)";

    // 记录一家外部知名企业的档案模板（代号、全称、标题前缀、文件名关键词）
    public record EnterpriseTenantSpec(String slug, String name, String titlePrefix, String filenameToken) {}

    // 11 家外部知名企业的预设名录，用来给它们各自建独立房间并认领手册
    public static final List<EnterpriseTenantSpec> EXTERNAL_ENTERPRISE_TENANTS = List.of(
            // GitLab 企业档案
            new EnterpriseTenantSpec("gitlab-inc", "GitLab Inc.", "[GitLab]", "gitlab"),
            // GitHub 企业档案
            new EnterpriseTenantSpec("github-inc", "GitHub Inc.", "[GitHub]", "github"),
            // 微软企业档案
            new EnterpriseTenantSpec("microsoft-corp", "Microsoft Corporation", "[Microsoft]", "microsoft"),
            // 谷歌企业档案
            new EnterpriseTenantSpec("google-llc", "Google LLC", "[Google]", "google"),
            // PostHog 企业档案
            new EnterpriseTenantSpec("posthog-inc", "PostHog Inc.", "[PostHog]", "posthog"),
            // Basecamp / 37signals 企业档案
            new EnterpriseTenantSpec("basecamp-37signals", "Basecamp / 37signals", "[Basecamp]", "basecamp"),
            // 苹果企业档案
            new EnterpriseTenantSpec("apple-inc", "Apple Inc.", "[Apple]", "apple"),
            // Atlassian 企业档案
            new EnterpriseTenantSpec("atlassian-corp", "Atlassian Corporation", "[Atlassian]", "atlassian"),
            // 亚马逊企业档案
            new EnterpriseTenantSpec("amazon-inc", "Amazon.com Inc.", "[Amazon]", "amazon"),
            // Netflix 企业档案
            new EnterpriseTenantSpec("netflix-inc", "Netflix Inc.", "[Netflix]", "netflix"),
            // Stripe 企业档案
            new EnterpriseTenantSpec("stripe-inc", "Stripe Inc.", "[Stripe]", "stripe")
    );

    // 系统配置面板
    private final AppProperties appProperties;
    // 公司空间数据库仓库
    private final WorkspaceRepository workspaceRepository;
    // 用户账号数据库仓库
    private final UserRepository userRepository;
    // 文档资料数据库仓库
    private final DocumentRepository documentRepository;
    // 文档切片数据库仓库
    private final DocumentChunkRepository chunkRepository;
    // 直接执行 SQL 的工具（用来无损搬运文档和向量）
    private final JdbcTemplate jdbcTemplate;
    // 密码加密绞肉机
    private final PasswordEncoder passwordEncoder;
    // 文档上传管理服务
    private final DocumentService documentService;
    // 文档解析切片入库服务
    private final DocumentIngestionService ingestionService;
    // 手动事务管家，确保批量搬家操作要么全成、要么全退回
    private final TransactionTemplate transactionTemplate;

    // 构造方法：把装修样板间需要的所有工具和仓库装配到位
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
        // 保存系统配置
        this.appProperties = appProperties;
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
        // 保存用户仓库
        this.userRepository = userRepository;
        // 保存文档仓库
        this.documentRepository = documentRepository;
        // 保存切片仓库
        this.chunkRepository = chunkRepository;
        // 保存 JDBC 执行器
        this.jdbcTemplate = jdbcTemplate;
        // 保存密码加密器
        this.passwordEncoder = passwordEncoder;
        // 保存文档服务
        this.documentService = documentService;
        // 保存文档解析入库服务
        this.ingestionService = ingestionService;
        // 保存事务模板
        this.transactionTemplate = transactionTemplate;
    }

    // Spring Boot 启动完成后自动点名执行一次演示数据检查与初始化
    @Override
    public void run(ApplicationArguments args) {
        // 取出配置里的演示开关和账号信息
        AppProperties.Demo demo = appProperties.getDemo();
        // 如果没开启演示播种开关，就啥也不干直接下班
        if (!demo.isSeedEnabled()) {
            // 退出初始化
            return;
        }
        // 如果虽然开了开关但忘了配管理员密码，就写条警告并跳过
        if (demo.getAdminPassword() == null || demo.getAdminPassword().isBlank()) {
            // 提示缺少管理员密码，安全起见不建空密码账号
            log.warn("APP_DEMO_SEED_ENABLED=true but DEMO_ADMIN_PASSWORD is empty; skipping demo seeding.");
            // 结束执行
            return;
        }
        // 尝试搭建所有演示空间和演示账号，出错也只记日志不弄崩整个程序
        try {
            // 算出超管密码（没单独配时借用管理员密码）
            String globalPwd = (demo.getGlobalAdminPassword() != null && !demo.getGlobalAdminPassword().isBlank())
                    ? demo.getGlobalAdminPassword()
                    : demo.getAdminPassword();
            // 第一步：确保全球超管空间和超管账号存在
            seedGlobalAdminWorkspace(demo.getGlobalAdminEmail(), globalPwd);

            // 第二步：确保星辰智联演示公司、3 个角色账号和 5 份制度文档就位
            Workspace starlink = seedDemoWorkspace(
                    demo.getWorkspaceName(),
                    demo.getAdminEmail(), demo.getAdminPassword(),
                    demo.getFinanceEmail(), demo.getFinancePassword().isBlank() ? demo.getAdminPassword() : demo.getFinancePassword(),
                    demo.getMemberEmail(), demo.getMemberPassword().isBlank() ? demo.getAdminPassword() : demo.getMemberPassword(),
                    resolveDemoDocsDirectory(demo.getDocsDir())
            );

            // Ensure all 11 independent enterprise tenant workspaces exist & re-home any third-party docs cleanly
            // 第三步：给 11 家外部名企建独立房间，把混在星辰智联里的名企手册搬回各自家
            int rehomed = rehomeThirdPartyEnterpriseDocs(starlink.getId());
            // 如果确实搬运了文档，就在日志里汇报搬了多少份
            if (rehomed > 0) {
                // 打印成功归位的文档数量
                log.info("Re-homed {} third-party enterprise documents out of '{}' into dedicated tenant workspaces",
                        rehomed, starlink.getSlug());
            }
        // 万一中途发生任何意外，记下详细错误日志但让系统继续对外服务
        } catch (Exception ex) {
            // 记录初始化失败的原因和堆栈
            log.error("Demo workspace seeding failed: {}", ex.getMessage(), ex);
        }
    }

    // 创建（或找回已有的）全球管理平台房间和超级管理员账号
    public Workspace seedGlobalAdminWorkspace(String globalAdminEmail, String globalAdminPassword) {
        // 先按固定代号找，找不到就新建一个“全球管理平台”并马上落盘
        Workspace globalWs = workspaceRepository.findBySlug(GLOBAL_WORKSPACE_SLUG).orElseGet(() -> {
            // 新建公司空间实体
            Workspace w = new Workspace();
            // 填上平台展示名字
            w.setName(GLOBAL_WORKSPACE_NAME);
            // 填上固定网址代号
            w.setSlug(GLOBAL_WORKSPACE_SLUG);
            // 标记为最高级平台套餐
            w.setPlan("PLATFORM");
            // 立刻保存并刷新到数据库
            return workspaceRepository.saveAndFlush(w);
        });
        // 确保全站超级管理员账号已经在这个空间里建好
        ensureUser(globalWs.getId(), globalAdminEmail, globalAdminPassword, "全球管理员", UserRole.GLOBAL_ADMIN, Department.GENERAL);
        // 返回全球管理空间对象
        return globalWs;
    }

    // 创建星辰智联演示公司、3 位不同权限员工并导入示范制度文档
    public Workspace seedDemoWorkspace(String workspaceName,
                                       String adminEmail, String adminPassword,
                                       String financeEmail, String financePassword,
                                       String memberEmail, String memberPassword,
                                       Path docsDir) throws IOException {
        // 按代号找星辰智联空间，没有就新建一个企业版空间
        Workspace workspace = workspaceRepository.findBySlug(DEMO_WORKSPACE_SLUG).orElseGet(() -> {
            // 新建工作空间对象
            Workspace w = new Workspace();
            // 设置公司名称
            w.setName(workspaceName);
            // 设置固定代号
            w.setSlug(DEMO_WORKSPACE_SLUG);
            // 设置为企业版套餐
            w.setPlan("ENTERPRISE");
            // 立刻存进数据库
            return workspaceRepository.saveAndFlush(w);
        });

        // 建好（或复用）星辰智联管理员账号
        User admin = ensureUser(workspace.getId(), adminEmail, adminPassword, "星辰智联管理员", UserRole.ADMIN, Department.GENERAL);
        // 建好（或复用）财务专员账号（能看全员+财务资料）
        ensureUser(workspace.getId(), financeEmail, financePassword, "星辰智联财务专员", UserRole.MEMBER, Department.FINANCE);
        // 建好（或复用）普通研发员工账号（只能看全员公开资料）
        ensureUser(workspace.getId(), memberEmail, memberPassword, "星辰智联普通员工", UserRole.MEMBER, Department.ENGINEERING);

        // 如果能找到演示文档目录，就把里面的制度文件自动读进知识库
        if (docsDir != null && Files.isDirectory(docsDir)) {
            // 批量把文件夹里的示范文档切块并建立索引
            ingestPolicyDirectory(workspace.getId(), admin.getId(), docsDir);
        // 找不到示范文档目录时，打条提醒日志
        } else {
            // 提醒未找到演示文档文件夹
            log.warn("Demo docs directory not found: {}", docsDir);
        }
        // 返回星辰智联工作空间对象
        return workspace;
    }

    /**
     * Idempotently ensures all 11 external enterprise tenant workspaces exist and atomically moves
     * any third-party handbooks currently stored inside starlinkWorkspaceId into their respective
     * independent enterprise tenant workspaces — preserving all existing embeddings (including native pgvector).
     * Uses TransactionTemplate explicitly so self-invocation from run() executes inside a real ACID transaction.
     */
    // 给 11 家知名企业建好各自房间，并把寄存在星辰智联里的名企手册无损搬过去（保留原有向量！）
    public int rehomeThirdPartyEnterpriseDocs(UUID starlinkWorkspaceId) {
        // 把整个搬家过程包进一个数据库事务里，保证文档和切片同步搬家不分裂
        Integer moved = transactionTemplate.execute(status -> {
            // 建一张按代号查找外部企业空间的对照表
            Map<String, Workspace> tenantBySlug = new LinkedHashMap<>();
            // 逐个检查 11 家外部名企，没有就马上替它建房间
            for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
                // 查找这家名企是否已有房间，没有就现场创建一个
                Workspace ws = workspaceRepository.findBySlug(spec.slug()).orElseGet(() -> {
                    // 创建新企业房间
                    Workspace created = new Workspace();
                    // 填上名企全称
                    created.setName(spec.name());
                    // 填上名企代号
                    created.setSlug(spec.slug());
                    // 开通企业版
                    created.setPlan("ENTERPRISE");
                    // 立刻保存进数据库
                    return workspaceRepository.saveAndFlush(created);
                });
                // 把这家名企的房间登记进对照表
                tenantBySlug.put(spec.slug(), ws);
            }

            // 查出目前放在星辰智联房间里的所有文档，准备逐份检查是不是“寄住客”
            List<Document> docsInStarlink = documentRepository.findByWorkspaceIdOrderByCreatedAtDesc(starlinkWorkspaceId);
            // 记录一共成功搬了多少份文档
            int movedCount = 0;

            // 遍历星辰智联里的每一份文档
            for (Document doc : docsInStarlink) {
                // 看看标题或文件名是不是属于那 11 家外部名企之一
                EnterpriseTenantSpec matched = matchExternalEnterprise(doc.getTitle(), doc.getFileName());
                // 如果不是外部名企的手册（而是星辰智联自己的制度），就留在原地不动
                if (matched == null) {
                    // 跳过这份文档，看下一份
                    continue;
                }
                // 找出它真正该去的那家外部名企房间
                Workspace targetWs = tenantBySlug.get(matched.slug());
                // 如果找不到目标房间或者本来就在目标房间，也跳过
                if (targetWs == null || targetWs.getId().equals(starlinkWorkspaceId)) {
                    // 无需搬运，看下一份
                    continue;
                }

                // Guard against unique constraint (workspace_id, content_hash) if target already holds an identical copy
                // 先查查目标企业房间里是不是已经有一模一样指纹的副本了，防止撞车报错
                Optional<Document> existingInTarget = documentRepository.findByWorkspaceIdAndContentHash(
                        targetWs.getId(), doc.getContentHash());
                // 如果目标房间里已经有这份手册，就把星辰智联里多出来的那份重复副本删掉
                if (existingInTarget.isPresent()) {
                    // 先删掉这份重复文档对应的所有知识切片
                    chunkRepository.deleteByWorkspaceIdAndDocumentId(starlinkWorkspaceId, doc.getId());
                    // 再删掉重复的文档记录
                    documentRepository.delete(doc);
                    // 记录已清理一份重复副本
                    log.info("Removed duplicate '{}' from starlink-tech-demo (already exists in '{}')",
                            doc.getFileName(), targetWs.getSlug());
                    // 继续处理下一份文档
                    continue;
                }

                // Atomically update workspace_id on both documents and document_chunks via JDBC so pgvector
                // embedding_vector and embedding_json remain 100% intact with zero re-embedding!
                // 直接用 SQL 改掉文档表的所属公司编号，完整保留 pgvector 向量不用花钱重新算
                int docUpdated = jdbcTemplate.update(
                        "UPDATE documents SET workspace_id = ? WHERE id = ? AND workspace_id = ?",
                        targetWs.getId(), doc.getId(), starlinkWorkspaceId);
                // 同步把这份文档名下所有知识切片的所属公司编号也一起改过去
                int chunksUpdated = jdbcTemplate.update(
                        "UPDATE document_chunks SET workspace_id = ? WHERE document_id = ? AND workspace_id = ?",
                        targetWs.getId(), doc.getId(), starlinkWorkspaceId);
                // 如果文档搬家成功，就把计数器加 1 并记日志
                if (docUpdated > 0) {
                    // 搬家计数加一
                    movedCount++;
                    // 打印搬家喜报（含一起搬过去的切片数）
                    log.info("Re-homed document '{}' ({} chunks) from '{}' -> '{}'",
                            doc.getFileName(), chunksUpdated, DEMO_WORKSPACE_SLUG, targetWs.getSlug());
                }
            }
            // 返回本次事务一共搬运的文档数
            return movedCount;
        });
        // 防止空指针，没搬动就返回 0
        return moved != null ? moved : 0;
    }

    // 通过标题标签（如 [GitLab]）或文件名前缀，认出这份文档属于哪家外部名企
    public EnterpriseTenantSpec matchExternalEnterprise(String title, String fileName) {
        // 安全处理空标题并去首尾空格
        String safeTitle = title == null ? "" : title.trim();
        // 把标题转成小写，方便不区分大小写地匹配
        String lowerTitle = safeTitle.toLowerCase(Locale.ROOT);
        // 把文件名转成小写
        String lowerFile = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);

        // 先按标题里的企业方括号标签（如 [Google]）挨个匹配
        for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
            // 如果标题包含这家名企的前缀标签，立刻认领成功
            if (lowerTitle.startsWith(spec.titlePrefix().toLowerCase(Locale.ROOT))
                    || lowerTitle.contains(spec.titlePrefix().toLowerCase(Locale.ROOT))) {
                // 返回匹配到的企业档案
                return spec;
            }
        }
        // Fallback match on filename pattern like "01-gitlab-..." .. "48-stripe-..."
        // 如果标题里没写标签，就退一步看文件名是不是像“01-gitlab-...”这样命名的
        for (EnterpriseTenantSpec spec : EXTERNAL_ENTERPRISE_TENANTS) {
            // 检查文件名是否符合“两位数字-企业名”或“企业名-”开头
            if (lowerFile.matches("^\\d{2}-" + spec.filenameToken() + ".*")
                    || lowerFile.startsWith(spec.filenameToken() + "-")) {
                // 返回匹配到的企业档案
                return spec;
            }
        }
        // 都不匹配说明这是星辰智联自己的文档，返回 null
        return null;
    }

    // 扫描示范文档文件夹，把里面所有支持的制度文件同步导入并切块建索引
    public void ingestPolicyDirectory(UUID workspaceId, UUID uploaderId, Path docsDir) throws IOException {
        // 准备装所有符合格式要求的示范文件路径
        List<Path> files;
        // 打开文件夹目录流（用 try-with-resources 确保用完自动关闭）
        try (var stream = Files.list(docsDir)) {
            // 筛选出普通文件里后缀是 md、txt、pdf 或 docx 的文件，并按名字排好序
            files = stream
                    // 排除子文件夹，只要真正的文件
                    .filter(Files::isRegularFile)
                    // 只挑出解析器能看懂的 4 种文档格式
                    .filter(p -> {
                        // 取出小写文件名
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        // 判断是不是受支持的扩展名
                        return name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".pdf") || name.endsWith(".docx");
                    })
                    // 按文件名从小到大排好导入顺序
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    // 收集成列表
                    .toList();
        }
        // 逐个读取文件并导入到知识库中
        for (Path file : files) {
            // 一口气把整个文件的原始字节读进内存
            byte[] bytes = Files.readAllBytes(file);
            // 拿到纯文件名
            String fileName = file.getFileName().toString();
            // 把字节按 UTF-8 转成文字，用来猜标题和保密等级
            String text = new String(bytes, StandardCharsets.UTF_8);
            // 从 Markdown 一级标题里抠出漂亮标题，抠不到就用文件名
            String title = extractMarkdownTitle(text, fileName);
            // 从文档头部或文件名推断这份文档的保密等级
            DocumentAccessLevel accessLevel = inferAccessLevel(fileName, text);
            // 根据文件名猜一个文档分类标签（如 HR、FINANCE）
            String category = inferCategory(fileName);

            // 同步保存文档并执行解析切片（如果已有同指纹文档则自动复用不重复导入）
            Document doc = documentService.createAndIngestSynchronously(
                    workspaceId, uploaderId, fileName, title, accessLevel, category, bytes);
            // 如果文档还不是 READY 状态（比如之前中断过），再补跑一次入库解析
            if (doc.getStatus() != DocumentStatus.READY) {
                // 立刻同步重新切块和建索引
                ingestionService.ingestNow(doc.getId(), workspaceId, uploaderId);
            }
        }
        // 打印示范文档全部播种完毕的好消息
        log.info("Demo workspace {} seeded with {} policy documents from {}", workspaceId, files.size(), docsDir);
    }

    // 在几个常见位置轮流找一找演示文档文件夹（兼容本地开发和 Docker 容器路径）
    public Path resolveDemoDocsDirectory(String configuredDir) {
        // 列出 4 个可能存放 demo-docs 的候选路径
        List<Path> candidates = List.of(
                Paths.get(configuredDir == null ? "../demo-docs" : configuredDir),
                Paths.get("./demo-docs"),
                Paths.get("../demo-docs"),
                Paths.get("/app/demo-docs")
        );
        // 挨个去硬盘上敲门，找到第一个真实存在的文件夹就返回
        for (Path candidate : candidates) {
            // 把相对路径整理成干净的绝对路径
            Path normalized = candidate.toAbsolutePath().normalize();
            // 如果这个文件夹真的存在，就用它了
            if (Files.isDirectory(normalized)) {
                // 返回找到的示范文档目录
                return normalized;
            }
        }
        // 兜了一圈都没找到就返回 null
        return null;
    }

    // 确保某个演示账号存在：已经有了就直接复用，没有就加密密码后新建
    private User ensureUser(UUID workspaceId, String email, String rawPassword, String fullName, UserRole role, Department dept) {
        // 把邮箱统一整理成去空格的小写
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        // 查查邮箱是否存在，不存在才新建保存
        return userRepository.findByEmailIgnoreCase(normalized).orElseGet(() -> {
            // 新建用户实体
            User u = new User();
            // 绑定到目标公司空间
            u.setWorkspaceId(workspaceId);
            // 设置邮箱
            u.setEmail(normalized);
            // 把明文密码放进加密绞肉机里加密后保存
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            // 设置中文显示姓名
            u.setFullName(fullName);
            // 设置角色
            u.setRole(role);
            // 设置所属部门
            u.setDepartment(dept);
            // 默认启用账号
            u.setActive(true);
            // 存进数据库并返回
            return userRepository.save(u);
        });
    }

    // 从 Markdown 文本里找出第一行“# 标题”作为文档正式标题
    private String extractMarkdownTitle(String text, String fallbackName) {
        // 按换行符一行行往下翻
        for (String line : text.split("\\r?\\n")) {
            // 去掉这行前后的空格
            String trimmed = line.trim();
            // 如果以“# ”开头，说明找到了大标题
            if (trimmed.startsWith("# ")) {
                // 剪掉开头的“# ”并去掉多余空格后返回
                return trimmed.substring(2).trim();
            }
        }
        // 整篇都没找到大标题，就拿文件名凑合顶上
        return fallbackName;
    }

    // 自动猜这份示范文档的保密级别（先看正文前 10 行声明，再看文件名）
    private DocumentAccessLevel inferAccessLevel(String fileName, String text) {
        // 把正文按行切开
        String[] lines = text.split("\\r?\\n");
        // 只检查开头的最多 10 行元信息区域
        int headerLimit = Math.min(lines.length, 10);
        // 逐行寻找有没有写“访问权限”字样
        for (int i = 0; i < headerLimit; i++) {
            // 取出当前这一行文字
            String line = lines[i];
            // 如果这行标明了“访问权限”
            if (line.contains("访问权限")) {
                // 写了 ADMIN_ONLY 就是仅管理员可见
                if (line.contains("ADMIN_ONLY")) return DocumentAccessLevel.ADMIN_ONLY;
                // 写了 FINANCE 就是财务和管理员可见
                if (line.contains("FINANCE")) return DocumentAccessLevel.FINANCE;
                // 写了 ALL_EMPLOYEES 就是全员公开
                if (line.contains("ALL_EMPLOYEES")) return DocumentAccessLevel.ALL_EMPLOYEES;
            }
        }
        // 正文里没写明时，再根据小写文件名来猜
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        // 合同类文件默认高度机密，仅管理员可见
        if (lowerName.contains("contract")) {
            // 返回仅管理员可见等级
            return DocumentAccessLevel.ADMIN_ONLY;
        }
        // 财务类文件默认设为财务部可见
        if (lowerName.contains("finance")) {
            // 返回财务可见等级
            return DocumentAccessLevel.FINANCE;
        }
        // 其他普通文档默认全员可见
        return DocumentAccessLevel.ALL_EMPLOYEES;
    }

    // 根据文件名里的关键词给示范文档贴上分类标签
    private String inferCategory(String fileName) {
        // 先把文件名转小写方便判断
        String lower = fileName.toLowerCase(Locale.ROOT);
        // 包含员工或手册字样的归到人事 HR 类
        if (lower.contains("employee") || lower.contains("handbook")) return "HR";
        // 包含差旅字样的归到差旅 TRAVEL 类
        if (lower.contains("travel")) return "TRAVEL";
        // 包含财务字样的归到财务 FINANCE 类
        if (lower.contains("finance")) return "FINANCE";
        // 包含售后或产品字样的归到客服支持 SUPPORT 类
        if (lower.contains("aftersales") || lower.contains("product")) return "SUPPORT";
        // 包含合同字样的归到法务 LEGAL 类
        if (lower.contains("contract")) return "LEGAL";
        // 其余都归到通用 GENERAL 类
        return "GENERAL";
    }
}
