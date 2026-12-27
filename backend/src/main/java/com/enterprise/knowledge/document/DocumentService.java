// 声明这个文件属于文档上传与管理模块
package com.enterprise.knowledge.document;

// 引入异常、哈希指纹工具、数据盒、解析路由、实体、仓库、向量库和事务同步工具
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.common.util.HashUtils;
import com.enterprise.knowledge.document.dto.DocumentDtos.*;
import com.enterprise.knowledge.document.parser.DocumentParserRouter;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.rag.VectorStore;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

// 图书馆总管理员：负责收新书（验格式、算指纹去重）、查书单、翻切片、重试加工和销毁旧书
@Service
public class DocumentService {

    // 文档信息数据库仓库
    private final DocumentRepository documentRepository;
    // 文档切片数据库仓库
    private final DocumentChunkRepository chunkRepository;
    // 用户数据库仓库（用来把上传人编号换成真实姓名）
    private final UserRepository userRepository;
    // 公司空间数据库仓库（用来把公司编号换成公司名）
    private final WorkspaceRepository workspaceRepository;
    // 硬盘文件保存和删除服务
    private final DocumentStorageService storageService;
    // 文件解析路由器（用来判断支不支持这种文件后缀）
    private final DocumentParserRouter parserRouter;
    // 文档后台加工流水线服务
    private final DocumentIngestionService ingestionService;
    // 向量库服务（删文档时同步清除向量索引）
    private final VectorStore vectorStore;
    // 权限检查保安
    private final AccessControlService accessControl;

    // 构造方法：把图书馆运行所需的全部助手和仓库交给总管理员
    public DocumentService(DocumentRepository documentRepository,
                           DocumentChunkRepository chunkRepository,
                           UserRepository userRepository,
                           WorkspaceRepository workspaceRepository,
                           DocumentStorageService storageService,
                           DocumentParserRouter parserRouter,
                           DocumentIngestionService ingestionService,
                           VectorStore vectorStore,
                           AccessControlService accessControl) {
        // 保存文档仓库
        this.documentRepository = documentRepository;
        // 保存切片仓库
        this.chunkRepository = chunkRepository;
        // 保存用户仓库
        this.userRepository = userRepository;
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
        // 保存硬盘存储服务
        this.storageService = storageService;
        // 保存解析路由器
        this.parserRouter = parserRouter;
        // 保存加工流水线服务
        this.ingestionService = ingestionService;
        // 保存向量存储
        this.vectorStore = vectorStore;
        // 保存权限检查服务
        this.accessControl = accessControl;
    }

    // 处理用户上传的新文档：验空、验格式、验权限、算指纹防重、存盘建档并派给加工车间
    @Transactional
    public DocumentResponse upload(UserPrincipal principal,
                                   MultipartFile file,
                                   String title,
                                   DocumentAccessLevel accessLevel,
                                   String category,
                                   UUID targetWorkspaceId,
                                   boolean synchronous) {
        // 第一关：不能上传空文件或者根本没选文件
        if (file == null || file.isEmpty()) {
            // 报错提醒必须传有内容的文件
            throw DomainExceptions.badRequest("VALIDATION_ERROR", "Uploaded file must not be empty");
        }
        // 取出原始文件名，万一浏览器没传就给个默认名字
        String originalName = file.getOriginalFilename() == null ? "document.txt" : file.getOriginalFilename().trim();
        // 提取文件后缀名（如 pdf、docx、md）
        String ext = extractExtension(originalName);
        // 第二关：检查我们的解析器认不认识这种文件格式
        if (!parserRouter.isSupported(ext)) {
            // 不支持的格式（比如 exe、mp4）直接礼貌拒绝
            throw DomainExceptions.badRequest("UNSUPPORTED_FILE_TYPE",
                    "Unsupported file type '." + ext + "'. Supported formats: .pdf, .docx, .txt, .md");
        }

        // 第三关：确认要把文件放进哪家公司房间（防止普通用户往别家公司传文件）
        UUID targetWsId = accessControl.resolveWriteWorkspaceId(principal, targetWorkspaceId);
        // 查出目标公司确保它真实存在
        Workspace targetWs = workspaceRepository.findById(targetWsId)
                .orElseThrow(() -> DomainExceptions.notFound("Target workspace not found"));

        // 确定文档保密等级，没指定就默认“全员可见”
        DocumentAccessLevel resolvedAccess = accessLevel != null ? accessLevel : DocumentAccessLevel.ALL_EMPLOYEES;
        // 第四关：不能上传比自己权限还高、连自己都没资格看的保密文档
        if (!principal.canAccess(resolvedAccess)) {
            // 权限不够，拦截上传
            throw DomainExceptions.forbidden("You cannot upload a document with access level higher than your permission: " + resolvedAccess);
        }

        // 把上传文件的完整字节内容读进内存
        byte[] bytes;
        // 尝试读取文件流
        try {
            // 读取全部文件字节
            bytes = file.getBytes();
        // 读取出错时返回 400 错误
        } catch (IOException e) {
            // 提示读取上传文件内容失败
            throw DomainExceptions.badRequest("VALIDATION_ERROR", "Failed to read uploaded file bytes");
        }

        // 给文件算一个独一无二的 SHA-256 指纹，防止重复上传同一份资料
        String contentHash = HashUtils.sha256Hex(bytes);
        // 去数据库查查这家公司是不是已经存过一模一样指纹的文件了
        Optional<Document> existing = documentRepository.findByWorkspaceIdAndContentHash(targetWsId, contentHash);
        // 如果已经存在一模一样的内容，就走秒传去重逻辑
        if (existing.isPresent()) {
            // 拿出那份早已存在的老文档
            Document dup = existing.get();
            // 如果那份老文档保密级别太高、当前用户无权查看，就不能把老文档详情暴露给他
            if (!principal.canAccess(dup.getAccessLevel())) {
                // 只告诉他内容重复冲突，不泄露老文档信息
                throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "Identical document content already exists in workspace");
            }
            // 用户有权查看，就直接返回老文档并把 deduplicated 标为 true
            return DocumentResponse.from(dup, targetWs.getName(), resolveUserName(dup.getUploadedBy()), true);
        }

        // 给新文档发一个全新的全球唯一身份证编号
        UUID docId = UUID.randomUUID();
        // 准备记录文件存到硬盘后的路径
        String storagePath;
        // 把文件字节真正写到硬盘上的专属公司目录里
        try {
            // 保存文件并拿到最终硬盘路径
            storagePath = storageService.save(targetWsId, docId, ext, bytes);
        // 硬盘写失败时抛出系统错误
        } catch (IOException e) {
            // 抛出保存失败异常
            throw new IllegalStateException("Failed to persist uploaded file", e);
        }

        // 决定展示标题：用户填了标题就用填的，没填就用去掉后缀的文件名
        String resolvedTitle = (title != null && !title.isBlank()) ? title.trim() : stripExtension(originalName);
        // 决定分类标签：统一转成大写，没填就默认 GENERAL
        String resolvedCategory = (category != null && !category.isBlank()) ? category.trim().toUpperCase(Locale.ROOT) : "GENERAL";

        // 填写新文档的图书馆登记卡
        Document doc = new Document();
        // 写上文档唯一编号
        doc.setId(docId);
        // 写上所属公司编号
        doc.setWorkspaceId(targetWsId);
        // 写上是谁上传的
        doc.setUploadedBy(principal.userId());
        // 写上标题
        doc.setTitle(resolvedTitle);
        // 写上原始文件名
        doc.setFileName(originalName);
        // 写上文件 MIME 类型，没识别到就用通用二进制类型
        doc.setContentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream");
        // 写上小写文件后缀
        doc.setFileExtension(ext);
        // 写上文件字节大小
        doc.setFileSize(bytes.length);
        // 写上硬盘存放路径
        doc.setStoragePath(storagePath);
        // 写上 SHA-256 防重指纹
        doc.setContentHash(contentHash);
        // 写上保密等级
        doc.setAccessLevel(resolvedAccess);
        // 写上分类标签
        doc.setCategory(resolvedCategory);
        // 初始状态设为 PENDING（排队待解析）
        doc.setStatus(DocumentStatus.PENDING);
        // 还没切块，切片数先记 0
        doc.setChunkCount(0);
        // 还没解析，页数先记 0
        doc.setPageCount(0);
        // 把登记卡正式存进数据库
        doc = documentRepository.save(doc);

        // 把关键编号存成 final 变量，交给事务提交后的回调使用
        final UUID savedDocId = doc.getId();
        // 锁定目标公司编号
        final UUID wsId = targetWsId;
        // 锁定上传者编号
        final UUID userId = principal.userId();

        // 等数据库事务真正提交落盘后，再通知加工车间来取件（避免车间查不到刚插的行！）
        if (synchronous) {
            // 如果当前在活跃事务里，就挂一个“提交后再干活”的钩子
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                // 注册事务提交后的同步回调
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    // 等数据库提交稳妥之后，立刻同步执行解析入库
                    @Override
                    public void afterCommit() {
                        // 马上同步加工这份文档
                        ingestionService.ingestNow(savedDocId, wsId, userId);
                    }
                });
            // 没在事务里就直接立刻同步加工
            } else {
                // 同步加工文档
                ingestionService.ingestNow(savedDocId, wsId, userId);
            }
        // 默认的异步模式：不等解析完，先给用户返回“已受理”，后台慢慢切
        } else {
            // 如果当前在活跃事务里，等提交完成后再发给后台小工人线程池
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                // 注册提交后触发异步任务的回调
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    // 数据库落盘后，立刻把任务丢进后台异步队列
                    @Override
                    public void afterCommit() {
                        // 派给后台小工人异步解析
                        ingestionService.ingestAsync(savedDocId, wsId, userId);
                    }
                });
            // 没在事务里就直接派给后台异步队列
            } else {
                // 派给后台小工人异步解析
                ingestionService.ingestAsync(savedDocId, wsId, userId);
            }
        }

        // 把刚建好的文档卡片返回给前端（标明是全新上传，非去重复用）
        return DocumentResponse.from(doc, targetWs.getName(), principal.fullName(), false);
    }

    // 专给系统内部初始化（如演示播种）用的快捷建档方法，自带指纹防重
    @Transactional
    public Document createAndIngestSynchronously(UUID workspaceId,
                                                 UUID uploadedBy,
                                                 String fileName,
                                                 String title,
                                                 DocumentAccessLevel accessLevel,
                                                 String category,
                                                 byte[] bytes) throws IOException {
        // 提取文件后缀名
        String ext = extractExtension(fileName);
        // 算出文件内容的 SHA-256 指纹
        String contentHash = HashUtils.sha256Hex(bytes);
        // 看看这家公司是不是早就导入过同一份文件
        Optional<Document> existing = documentRepository.findByWorkspaceIdAndContentHash(workspaceId, contentHash);
        // 如果已经存在同指纹文档，就不重复建档
        if (existing.isPresent()) {
            // 取出已有文档
            Document doc = existing.get();
            // 如果上次解析没成功，顺手补跑一次同步加工
            if (doc.getStatus() != DocumentStatus.READY) {
                // 立刻同步解析入库
                ingestionService.ingestNow(doc.getId(), workspaceId, uploadedBy);
                // 重新查出最新状态返回
                return documentRepository.findByIdAndWorkspaceId(doc.getId(), workspaceId).orElse(doc);
            }
            // 早就就绪了，直接返回现成文档
            return doc;
        }
        // 给这份新示范文档生成唯一编号
        UUID docId = UUID.randomUUID();
        // 把文件字节存到硬盘目录里
        String storagePath = storageService.save(workspaceId, docId, ext, bytes);
        // 新建文档登记实体并逐项填写信息
        Document doc = new Document();
        // 写入文档编号
        doc.setId(docId);
        // 写入所属公司编号
        doc.setWorkspaceId(workspaceId);
        // 写入上传者编号
        doc.setUploadedBy(uploadedBy);
        // 写入标题（空标题就拿去后缀文件名兜底）
        doc.setTitle(title != null && !title.isBlank() ? title : stripExtension(fileName));
        // 写入原文件名
        doc.setFileName(fileName);
        // 示范文档主要是 Markdown 文本
        doc.setContentType("text/markdown");
        // 写入后缀名
        doc.setFileExtension(ext);
        // 写入字节大小
        doc.setFileSize(bytes.length);
        // 写入硬盘路径
        doc.setStoragePath(storagePath);
        // 写入防重指纹
        doc.setContentHash(contentHash);
        // 写入保密等级
        doc.setAccessLevel(accessLevel);
        // 写入大写分类名
        doc.setCategory(category != null ? category.toUpperCase(Locale.ROOT) : "GENERAL");
        // 初始状态设为待加工
        doc.setStatus(DocumentStatus.PENDING);
        // 立刻保存并刷新到数据库
        doc = documentRepository.saveAndFlush(doc);
        // 返回建好的文档实体
        return doc;
    }

    // 查书架：按公司隔离和角色保密等级过滤，只展示当前用户有权看到的文档
    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(UserPrincipal principal,
                                                DocumentStatus statusFilter,
                                                String categoryFilter,
                                                DocumentAccessLevel accessFilter,
                                                String queryFilter,
                                                UUID requestedWorkspaceId) {
        // 先让保安算出这次能查哪家公司（超管不选公司时返回 null 表示看全站）
        UUID scopeWs = accessControl.resolveTargetWorkspaceScope(principal, requestedWorkspaceId);
        // 再让保安算出当前用户有权查看哪些保密级别
        Set<DocumentAccessLevel> allowedLevels = accessControl.resolveAllowedAccessLevels(principal, accessFilter);

        // 从数据库查出符合公司范围和保密等级的全部文档（按上传时间倒序）
        List<Document> docs = (scopeWs == null)
                ? documentRepository.findByAccessLevelInOrderByCreatedAtDesc(allowedLevels)
                : documentRepository.findByWorkspaceIdAndAccessLevelInOrderByCreatedAtDesc(scopeWs, allowedLevels);

        // 提前建好“用户编号 -> 真实姓名”速查表，避免每条文档单独查一次库
        Map<UUID, String> userNames = (scopeWs == null
                ? userRepository.findAllByOrderByCreatedAtAsc()
                : userRepository.findByWorkspaceIdOrderByCreatedAtAsc(scopeWs))
                .stream()
                .collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));

        // 提前建好“公司编号 -> 公司名”速查表
        Map<UUID, String> workspaceNames = workspaceRepository.findAll().stream()
                .collect(Collectors.toMap(Workspace::getId, Workspace::getName, (a, b) -> a));

        // 把搜索关键字去空格转小写，方便模糊匹配
        String q = queryFilter == null ? null : queryFilter.trim().toLowerCase(Locale.ROOT);
        // 把分类筛选词去空格转小写
        String cat = categoryFilter == null ? null : categoryFilter.trim().toLowerCase(Locale.ROOT);

        // 按状态、分类、标题/文件名关键字层层筛选，最后打包成展示卡片列表
        return docs.stream()
                // 按处理状态过滤（没选就全放行）
                .filter(d -> statusFilter == null || d.getStatus() == statusFilter)
                // 按分类精准过滤（不区分大小写）
                .filter(d -> cat == null || cat.isEmpty() || d.getCategory().toLowerCase(Locale.ROOT).equals(cat))
                // 按关键字模糊匹配标题或文件名
                .filter(d -> q == null || q.isEmpty()
                        || d.getTitle().toLowerCase(Locale.ROOT).contains(q)
                        || d.getFileName().toLowerCase(Locale.ROOT).contains(q))
                // 给每份文档贴上公司名和上传人姓名
                .map(d -> DocumentResponse.from(
                        d,
                        workspaceNames.getOrDefault(d.getWorkspaceId(), ""),
                        userNames.getOrDefault(d.getUploadedBy(), "Workspace User"),
                        false))
                // 收集成列表返回
                .toList();
    }

    // 查看单份文档的详情卡片（会严格核对公司归属和保密权限）
    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UserPrincipal principal, UUID documentId) {
        // 先在允许的公司范围内找出这份文档
        Document doc = findAccessibleDocument(principal, documentId);
        // 再让保安检查用户有没有资格看这个保密级别
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());
        // 打包文档详情、公司名和上传人名字返回
        return DocumentResponse.from(
                doc,
                resolveWorkspaceName(doc.getWorkspaceId()),
                resolveUserName(doc.getUploadedBy()),
                false
        );
    }

    // 分页查看某份文档切出来的知识片段列表
    @Transactional(readOnly = true)
    public List<DocumentChunkResponse> getDocumentChunks(UserPrincipal principal, UUID documentId, Integer limit, Integer offset) {
        // 先找出文档并确认所属公司合法
        Document doc = findAccessibleDocument(principal, documentId);
        // 检查用户是否有权查看这份文档的保密等级
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());

        // 把起始偏移量整理成不小于 0 的安全数
        int safeOffset = offset == null ? 0 : Math.max(0, offset);
        // 把单次查询条数限制在 1 到 2000 之间，默认 500
        int safeLimit = limit == null ? 500 : Math.max(1, Math.min(2000, limit));

        // 算出这次最多要从数据库拉取多少条（封顶 2000 条）
        int fetchSize = Math.min(2000, safeOffset + safeLimit);
        // 只查轻量投影字段（不拉巨大的向量数字，速度极快）
        var projections = chunkRepository.findDocumentChunkProjections(
                doc.getWorkspaceId(), documentId, PageRequest.of(0, fetchSize));

        // 如果翻页已经翻过头了，直接返回空列表
        if (safeOffset >= projections.size()) {
            // 没有更多切片了
            return List.of();
        }
        // 算出这一页的结束下标
        int end = Math.min(projections.size(), safeOffset + safeLimit);
        // 截出这一页的切片并转成前端展示卡片
        return projections.subList(safeOffset, end)
                .stream()
                .map(DocumentChunkResponse::fromProjection)
                .toList();
    }

    // 重新触发一份文档的解析切片流水线（常用于修复 FAILED 文档）
    @Transactional
    public DocumentResponse retryIngestion(UserPrincipal principal, UUID documentId) {
        // 找出目标文档并核对公司边界
        Document doc = findAccessibleDocument(principal, documentId);
        // 核对用户对该文档保密等级的访问权限
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());
        // 把状态重置回 PENDING，清掉旧错误信息
        doc.setStatus(DocumentStatus.PENDING);
        // 擦除之前的失败原因
        doc.setErrorMessage(null);
        // 保存重置后的文档记录
        doc = documentRepository.save(doc);

        // 锁定文档所属公司和操作人编号，等事务提交后发给后台线程
        final UUID wsId = doc.getWorkspaceId();
        // 锁定当前操作者编号
        final UUID userId = principal.userId();
        // 挂钩子：确保数据库状态提交稳妥后，再让后台小工人开工
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            // 事务提交完成后立刻触发异步重新加工
            @Override
            public void afterCommit() {
                // 重新送进异步加工队列
                ingestionService.ingestAsync(documentId, wsId, userId);
            }
        });
        // 返回重置后的文档卡片给前端刷新状态
        return DocumentResponse.from(
                doc,
                resolveWorkspaceName(doc.getWorkspaceId()),
                resolveUserName(doc.getUploadedBy()),
                false
        );
    }

    // 彻底删除一份文档：只有管理员或上传者本人能删，连向量、切片、记录和硬盘文件一起扫干净
    @Transactional
    public void deleteDocument(UserPrincipal principal, UUID documentId) {
        // 先找出目标文档（普通用户只能找到自家公司的）
        Document doc = findAccessibleDocument(principal, documentId);
        // 如果既不是管理员也不是当初上传这份文档的人，就禁止删除
        if (!principal.isAdmin() && !doc.getUploadedBy().equals(principal.userId())) {
            // 抛出 403 无权删除错误
            throw DomainExceptions.forbidden("Only administrators or the uploader can delete this document");
        }
        // 第一步：把向量库里对应的向量索引删干净
        vectorStore.deleteByDocument(doc.getWorkspaceId(), documentId);
        // 第二步：把数据库里所有关联的知识切片删干净
        chunkRepository.deleteByWorkspaceIdAndDocumentId(doc.getWorkspaceId(), documentId);
        // 先记下硬盘文件路径，等删完数据库记录再去清理硬盘
        String storagePath = doc.getStoragePath();
        // 第三步：删掉文档主表记录
        documentRepository.delete(doc);
        // 第四步：悄悄删掉硬盘上的原始上传文件
        storageService.deleteQuietly(storagePath);
    }

    // 小帮手：按公司范围安全查找文档（超管可跨公司找，普通人锁死在自己公司内）
    private Document findAccessibleDocument(UserPrincipal principal, UUID documentId) {
        // 超级管理员可以按编号找平台里任意文档
        if (principal.isGlobalAdmin()) {
            // 全局查找，找不到就报 404
            return documentRepository.findById(documentId)
                    .orElseThrow(() -> DomainExceptions.notFound("Document not found"));
        }
        // 非超管必须同时匹配文档编号和自己公司的编号，严防跨公司偷看
        return documentRepository.findByIdAndWorkspaceId(documentId, principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Document not found"));
    }

    // 小帮手：根据公司编号查公司名称，查不到就返回空串
    private String resolveWorkspaceName(UUID workspaceId) {
        // 查库并提取名称
        return workspaceRepository.findById(workspaceId)
                .map(Workspace::getName)
                .orElse("");
    }

    // 小帮手：根据用户编号查上传人姓名，查不到就显示默认称呼
    private String resolveUserName(UUID userId) {
        // 查库并提取姓名
        return userRepository.findById(userId)
                .map(User::getFullName)
                .orElse("Workspace User");
    }

    // 小帮手：从文件名里抠出最后一个点后面的小写后缀名（如 "a.PDF" -> "pdf"）
    private String extractExtension(String fileName) {
        // 找到最后一个小数点的位置
        int dot = fileName.lastIndexOf('.');
        // 如果根本没有点或者点就在最后一个字符，说明没后缀
        if (dot < 0 || dot == fileName.length() - 1) {
            // 返回空后缀
            return "";
        }
        // 截出点后面的文字并转成小写
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    // 小帮手：把文件名后面的扩展名剪掉，留作默认标题（如 "手册.pdf" -> "手册"）
    private String stripExtension(String fileName) {
        // 找到最后一个小数点的位置
        int dot = fileName.lastIndexOf('.');
        // 有后缀就剪掉后缀，没有就原样返回
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
