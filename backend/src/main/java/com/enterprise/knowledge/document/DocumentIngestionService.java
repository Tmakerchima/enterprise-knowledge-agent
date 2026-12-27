// 声明这个文件属于文档解析与入库流水线模块
package com.enterprise.knowledge.document;

// 引入 AI 向量化客户端、费用统计、系统配置、切块器、解析路由器、实体、向量库和异步事务工具
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.dto.AiDtos.AiEmbeddingResponse;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.document.chunker.SemanticTextChunker;
import com.enterprise.knowledge.document.chunker.SemanticTextChunker.TextChunk;
import com.enterprise.knowledge.document.parser.DocumentParserRouter;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.rag.VectorStore;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

// 文档加工流水线车间：把上传的生文件依次“拆字 -> 切块 -> 变向量 -> 存进知识库”
@Service
public class DocumentIngestionService {

    // 车间运行日志记录本
    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);
    // 当云端临时磁盘重启且数据库也没有存量切片时，返回给用户的友好中文提示（绝不暴露服务器内部路径）
    public static final String EPHEMERAL_DISK_MISSING_MESSAGE =
            "云端容器重启后临时原文件已释放，请重新上传该文档以重建索引";

    // 文档主表数据库仓库
    private final DocumentRepository documentRepository;
    // 文档切片数据库仓库
    private final DocumentChunkRepository chunkRepository;
    // 本地硬盘文件读写管家
    private final DocumentStorageService storageService;
    // 文件解析调度员（按后缀派给 PDF/DOCX/MD 解析器）
    private final DocumentParserRouter parserRouter;
    // 智能切菜机，把长文章切成带重叠边界的知识小块
    private final SemanticTextChunker chunker;
    // AI 大模型客户端，用来把每块文字翻译成数字向量
    private final AiModelClient aiModelClient;
    // AI 费用记账员，记录每次算向量花了多少 token
    private final AiUsageService aiUsageService;
    // 向量存储仓库，负责把切片和数字向量一起建好检索索引
    private final VectorStore vectorStore;
    // JSON 转换小工具
    private final JsonUtils jsonUtils;
    // 数据库事务管家，保证最后整批写入原子完成
    private final TransactionTemplate transactionTemplate;
    // 系统配置面板，用来找到内置演示文档目录作为兜底救援源
    private final AppProperties appProperties;

    // 构造方法：把整条加工流水线上的所有机器装配好
    public DocumentIngestionService(DocumentRepository documentRepository,
                                    DocumentChunkRepository chunkRepository,
                                    DocumentStorageService storageService,
                                    DocumentParserRouter parserRouter,
                                    SemanticTextChunker chunker,
                                    AiModelClient aiModelClient,
                                    AiUsageService aiUsageService,
                                    VectorStore vectorStore,
                                    JsonUtils jsonUtils,
                                    TransactionTemplate transactionTemplate,
                                    AppProperties appProperties) {
        // 保存文档仓库
        this.documentRepository = documentRepository;
        // 保存切片仓库
        this.chunkRepository = chunkRepository;
        // 保存文件存储服务
        this.storageService = storageService;
        // 保存解析路由器
        this.parserRouter = parserRouter;
        // 保存文本切块器
        this.chunker = chunker;
        // 保存 AI 客户端
        this.aiModelClient = aiModelClient;
        // 保存用量统计服务
        this.aiUsageService = aiUsageService;
        // 保存向量库
        this.vectorStore = vectorStore;
        // 保存 JSON 工具
        this.jsonUtils = jsonUtils;
        // 保存事务模板
        this.transactionTemplate = transactionTemplate;
        // 保存系统配置
        this.appProperties = appProperties;
    }

    // 放到后台“doc-ingest-”小工人线程池里悄悄加工文档，不卡住用户上传页面
    @Async("ingestionTaskExecutor")
    public void ingestAsync(UUID documentId, UUID workspaceId, UUID userId) {
        // 直接调用核心加工流水线
        ingestNow(documentId, workspaceId, userId);
    }

    // 核心四步加工流水线：解析文字 -> 切分知识块 -> 批量算向量 -> 原子落盘标就绪
    public void ingestNow(UUID documentId, UUID workspaceId, UUID userId) {
        // 先去数据库查这份文档还在不在（可能刚上传就被用户删了）
        Optional<Document> docOpt = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId);
        // 如果找不到文档，打条警告后直接收工
        if (docOpt.isEmpty()) {
            // 记录文档失踪，放弃加工
            log.warn("Document {} not found in workspace {} during ingestion", documentId, workspaceId);
            // 退出流程
            return;
        }
        // 取出这份等待加工的文档记录
        Document doc = docOpt.get();

        // 把四步加工包在 try-catch 里，任何一步出错都能把状态改成 FAILED 并留下原因
        try {
            // 1. PARSING
            // 第一步：把状态亮成“正在解析文字”
            updateStatus(doc, DocumentStatus.PARSING, null);
            // 优先从上传原文件解析；若云端容器重启清掉了临时原文件，则依次尝试内置 demo-docs 与数据库已有切片兜底重建
            ParsedDocument parsed = resolveParsedDocument(doc, workspaceId, documentId);
            // 如果整份文件抽不出任何可读文字（比如纯扫描图片），就报错提醒
            if (parsed.sections().isEmpty()) {
                // 抛出无可提取文字的错误
                throw new IllegalArgumentException("No readable text content extracted from document");
            }
            // 记下解析出来的总页数
            doc.setPageCount(parsed.pageCount());

            // 2. CHUNKING
            // 第二步：把状态亮成“正在切分知识块”
            updateStatus(doc, DocumentStatus.CHUNKING, null);
            // 用智能切菜机把整篇文章切成大小合适、上下文连贯的知识片段
            List<TextChunk> textChunks = chunker.chunk(parsed);
            // 如果一块有效文字都没切出来，也报错
            if (textChunks.isEmpty()) {
                // 抛出零切片错误
                throw new IllegalArgumentException("Document produced zero indexable text chunks");
            }

            // 3. EMBEDDING (in batches of 64 to keep heap bounded and stay within provider batch limits)
            // 第三步：把状态亮成“正在计算语义向量”
            updateStatus(doc, DocumentStatus.EMBEDDING, null);
            // 把所有知识块的纯文本提取成一个列表，准备批量送去算向量
            List<String> chunkTexts = textChunks.stream().map(TextChunk::content).toList();
            // 准备一个大篮子，按顺序装所有算好的数字向量
            List<double[]> allEmbeddings = new ArrayList<>(chunkTexts.size());
            // 先记下默认使用的向量模型名称
            String embeddingModel = aiModelClient.embeddingModelName();
            // 每批最多送 64 块去算向量，防止内存爆掉或超过 AI 接口单次上限
            int embedBatchSize = 64;
            // 按每批 64 块分批调用 AI 接口算向量
            for (int start = 0; start < chunkTexts.size(); start += embedBatchSize) {
                // 算出本批结束位置（最后一批别越界）
                int end = Math.min(chunkTexts.size(), start + embedBatchSize);
                // 截取这一批要算向量的文本片段
                List<String> subTexts = chunkTexts.subList(start, end);
                // 调用 AI 向量化接口把文字变成高维数字指纹
                AiEmbeddingResponse embResponse = aiModelClient.embed(subTexts);
                // 更新实际使用的模型名
                embeddingModel = embResponse.model();
                // 把这次算向量消耗的 token 和耗时记进费用账本
                aiUsageService.recordUsage(
                        workspaceId, userId, null, "EMBEDDING",
                        embResponse.provider(), embResponse.model(),
                        embResponse.usage(), embResponse.latencyMs(), true, null
                );
                // 把这一批算好的向量倒进大篮子
                allEmbeddings.addAll(embResponse.embeddings());
            }

            // 严格核对：算出来的向量数量必须和切片数量一一对应，不能少一个
            if (allEmbeddings.size() != textChunks.size()) {
                // 数量对不上时报错，防止张冠李戴
                throw new IllegalStateException("Embedding count mismatch: expected "
                        + textChunks.size() + " got " + allEmbeddings.size());
            }
            // 锁定最终使用的向量模型名，方便下面事务块里引用
            final String resolvedEmbeddingModel = embeddingModel;

            // 4. Persist chunks + embeddings atomically & mark READY
            // 第四步：在一个数据库事务里清旧切片、存新切片和向量，并把文档点亮为 READY
            transactionTemplate.executeWithoutResult(status -> {
                // 如果之前解析残留过旧切片，先全部清理干净
                chunkRepository.deleteByWorkspaceIdAndDocumentId(workspaceId, documentId);
                // 立刻冲刷删除操作，避免和下面新插入的索引序号撞车
                chunkRepository.flush();
                // 准备装所有待入库的切片实体对象
                List<DocumentChunk> entities = new ArrayList<>(textChunks.size());
                // 把每一块切好的 TextChunk 包装成数据库实体并贴上详细标签
                for (TextChunk tc : textChunks) {
                    // 新建一个切片数据库实体
                    DocumentChunk entity = new DocumentChunk();
                    // 标记所属公司空间
                    entity.setWorkspaceId(workspaceId);
                    // 标记属于哪份文档
                    entity.setDocumentId(documentId);
                    // 标记是第几块切片
                    entity.setChunkIndex(tc.chunkIndex());
                    // 标记出自原文第几页
                    entity.setPageNumber(tc.pageNumber());
                    // 标记出自哪个章节标题
                    entity.setSectionTitle(tc.sectionTitle());
                    // 标记出自第几个段落
                    entity.setParagraphIndex(tc.paragraphIndex());
                    // 写入切片正文内容
                    entity.setContent(tc.content());
                    // 写入估算的 token 数量
                    entity.setTokenCount(tc.tokenEstimate());
                    // 继承文档的保密权限等级（搜索时按此做权限过滤）
                    entity.setAccessLevel(doc.getAccessLevel());
                    // 继承文档的分类标签
                    entity.setCategory(doc.getCategory());
                    // 记下这块切片是用哪个模型算出的向量
                    entity.setEmbeddingModel(resolvedEmbeddingModel);
                    // 准备一个扩展信息小字典，方便溯源展示
                    Map<String, Object> meta = new LinkedHashMap<>();
                    // 记下原文件名
                    meta.put("fileName", doc.getFileName());
                    // 记下文档标题
                    meta.put("documentTitle", doc.getTitle());
                    // 记下保密级别名
                    meta.put("accessLevel", doc.getAccessLevel().name());
                    // 记下文档分类
                    meta.put("category", doc.getCategory());
                    // 记下页码
                    meta.put("pageNumber", tc.pageNumber());
                    // 记下章节标题
                    meta.put("sectionTitle", tc.sectionTitle());
                    // 记下段落序号
                    meta.put("paragraphIndex", tc.paragraphIndex());
                    // 把扩展字典转成 JSON 字符串存起来
                    entity.setMetadataJson(jsonUtils.toJson(meta));
                    // 装进批量入库列表
                    entities.add(entity);
                }

                // 把所有切片和它们对应的数字向量一起写进向量数据库建立索引
                vectorStore.indexChunks(entities, allEmbeddings);

                // 重新查出最新文档记录并盖上“READY 已就绪”印章
                Document fresh = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId).orElseThrow();
                // 写入最终页数
                fresh.setPageCount(parsed.pageCount());
                // 写入最终切片总数
                fresh.setChunkCount(entities.size());
                // 状态改为 READY，现在大家就能搜到这份文档了！
                fresh.setStatus(DocumentStatus.READY);
                // 清空以前可能残留的错误提示
                fresh.setErrorMessage(null);
                // 保存文档最新状态
                documentRepository.save(fresh);
            });

            // 在日志里报喜：这份文档已经加工完毕、成功入库
            log.info("Ingested document '{}' ({}) in workspace {}: {} chunks via {} vector store",
                    doc.getFileName(), documentId, workspaceId, textChunks.size(), vectorStore.mode());
        // 如果任何一步掉链子报错了，捕获异常并把失败原因写回文档记录
        } catch (Exception ex) {
            // 打印详细报错日志方便工程师排查
            log.error("Document ingestion failed for {} ({}): {}", doc.getFileName(), documentId, ex.getMessage(), ex);
            // 把文档状态标为 FAILED，并截断过长的错误信息存进数据库给前端看
            updateStatus(doc, DocumentStatus.FAILED, truncate(ex.getMessage(), 1000));
        }
    }

    // 三级解析兜底器：原上传文件 -> 内置演示文档目录 -> 数据库已有切片，全部缺失才给友好中文提示
    private ParsedDocument resolveParsedDocument(Document doc, UUID workspaceId, UUID documentId) throws IOException {
        // 路线 1：最常规的情况，上传时的原始文件还稳稳躺在本地硬盘里
        if (storageService.exists(doc.getStoragePath())) {
            // 读取原始文件字节并交给对应格式的解析器
            byte[] fileBytes = storageService.load(doc.getStoragePath());
            // 解析并返回结构化文档
            return parserRouter.parse(doc.getFileExtension(), fileBytes, doc.getFileName());
        }

        // 路线 2（云端临时盘兜底 A）：去内置 demo-docs 文件夹找同名示范文档顶上
        Path demoFallback = findBuiltInDemoFile(doc.getFileName());
        // 如果找到了同名内置示范文件，直接从示范文件重新解析
        if (demoFallback != null) {
            // 记录已通过内置演示文档救回重试任务
            log.info("Original upload '{}' missing on ephemeral disk; falling back to built-in demo file {}",
                    doc.getStoragePath(), demoFallback);
            // 读取内置示范文件字节
            byte[] demoBytes = Files.readAllBytes(demoFallback);
            // 正常解析成结构化章节并返回
            return parserRouter.parse(doc.getFileExtension(), demoBytes, doc.getFileName());
        }

        // 路线 3（云端临时盘兜底 B）：查 PostgreSQL 里之前存好的历史切片，把它们还原成干净段落重建向量索引
        List<DocumentChunk> existingChunks = chunkRepository
                .findByWorkspaceIdAndDocumentIdOrderByChunkIndexAsc(workspaceId, documentId);
        // 只要数据库里还有这份文档的切片，就能无损重建向量，不用让用户重新上传
        if (!existingChunks.isEmpty()) {
            // 记录已通过数据库存量切片救回重试任务
            log.info("Original upload '{}' missing on ephemeral disk; rebuilding '{}' from {} existing DB chunks",
                    doc.getStoragePath(), doc.getFileName(), existingChunks.size());
            // 把数据库里的旧切片还原成干净的 ParsedDocument
            return rebuildParsedDocumentFromChunks(doc, existingChunks);
        }

        // 两条兜底路线全都没着落时，抛出友好中文错误（绝不把服务器内部路径 /app/uploads/... 露给用户）
        throw new IllegalStateException(EPHEMERAL_DISK_MISSING_MESSAGE);
    }

    // 去几个常见示范文档目录里按安全文件名寻找同名内置文件（防路径穿越攻击）
    private Path findBuiltInDemoFile(String fileName) {
        // 文件名为空直接返回找不到
        if (fileName == null || fileName.isBlank()) {
            // 返回 null
            return null;
        }
        // 只保留纯文件名部分，彻底杜绝 "../" 这类越界花招
        String safeFileName = Paths.get(fileName).getFileName().toString();
        // 如果清洗后的文件名和原名不一致说明含路径分隔符，拒绝查找
        if (!safeFileName.equals(fileName.trim())) {
            // 返回 null 保安全
            return null;
        }
        // 读取配置里的示范文档路径，默认 ../demo-docs
        String configuredDir = appProperties.getDemo() != null ? appProperties.getDemo().getDocsDir() : "../demo-docs";
        // 依次检查本地和 Docker 容器中可能存放 demo-docs 的四个标准位置
        List<Path> candidateDirs = List.of(
                Paths.get(configuredDir == null || configuredDir.isBlank() ? "../demo-docs" : configuredDir),
                Paths.get("./demo-docs"),
                Paths.get("../demo-docs"),
                Paths.get("/app/demo-docs")
        );
        // 逐个目录查找同名常规文件
        for (Path dir : candidateDirs) {
            // 整理目录为规范绝对路径
            Path normDir = dir.toAbsolutePath().normalize();
            // 目录不存在就直接看下一个
            if (!Files.isDirectory(normDir)) {
                // 跳过不存在的目录
                continue;
            }
            // 拼出目标示范文件路径并做越界校验
            Path candidate = normDir.resolve(safeFileName).normalize();
            // 确保文件确实落在示范目录内部并且是可读的常规文件
            if (candidate.startsWith(normDir) && Files.isRegularFile(candidate)) {
                // 找到啦！立刻返回该示范文件路径
                return candidate;
            }
        }
        // 没找到同名内置示范文件
        return null;
    }

    // 把数据库里存着的旧切片剥掉重复章节帽子后，还原成干干净净的 ParsedDocument 重新走切块和向量化
    private ParsedDocument rebuildParsedDocumentFromChunks(Document doc, List<DocumentChunk> chunks) {
        // 准备装还原出来的结构化段落列表
        List<ParsedSection> sections = new ArrayList<>(chunks.size());
        // 计算最大页码（至少保底为 1 或原文档页数）
        int maxPage = Math.max(1, doc.getPageCount());
        // 逐条切片还原成段落
        for (DocumentChunk chunk : chunks) {
            // 读取切片所属章节名（空值转空串）
            String sectionTitle = chunk.getSectionTitle() == null ? "" : chunk.getSectionTitle().trim();
            // 读取切片正文并清理两头空白
            String body = chunk.getContent() == null ? "" : chunk.getContent().trim();
            // 跳过空切片
            if (body.isEmpty()) {
                // 看下一块
                continue;
            }
            // 剥掉上次切块器自动加上的“【章节标题】\n”帽子，避免再次切块时戴上两顶帽子
            if (!sectionTitle.isBlank()) {
                // 拼出上次切块器加上的章节头前缀
                String headerPrefix = "【" + sectionTitle + "】";
                // 如果正文开头正是这顶章节帽，就温柔摘掉它
                if (body.startsWith(headerPrefix)) {
                    // 截掉章节帽并去掉紧随其后的换行空白
                    body = body.substring(headerPrefix.length()).stripLeading();
                }
            }
            // 摘完帽子如果还剩有效文字，就加入还原段落表
            if (!body.isEmpty()) {
                // 保证页码至少是 1
                int page = Math.max(1, chunk.getPageNumber());
                // 更新记录的最大页码
                maxPage = Math.max(maxPage, page);
                // 封装成标准 ParsedSection
                sections.add(new ParsedSection(page, sectionTitle, chunk.getParagraphIndex(), body));
            }
        }
        // 打包成完整的 ParsedDocument 返回给后续切块和算向量流程
        return new ParsedDocument(maxPage, sections);
    }

    // 独立小事务：随时向数据库更新文档当前跑到哪个加工环节了
    private void updateStatus(Document doc, DocumentStatus status, String errorMessage) {
        // 用独立事务立刻提交状态，这样前端轮询进度条能实时看到变化
        transactionTemplate.executeWithoutResult(tx -> {
            // 查出最新文档行，改完状态马上保存
            documentRepository.findByIdAndWorkspaceId(doc.getId(), doc.getWorkspaceId()).ifPresent(fresh -> {
                // 更新当前阶段状态
                fresh.setStatus(status);
                // 更新错误原因（正常阶段传 null）
                fresh.setErrorMessage(errorMessage);
                // 落盘保存
                documentRepository.save(fresh);
            });
        });
    }

    // 把过长的错误消息裁剪到指定最大长度，避免撑爆数据库字段
    private String truncate(String s, int max) {
        // 如果异常本身没写消息，就给一句兜底提示
        if (s == null) return "Unknown ingestion error";
        // 不超长直接原样返回，超长就只留前面 max 个字
        return s.length() <= max ? s : s.substring(0, max);
    }
}
