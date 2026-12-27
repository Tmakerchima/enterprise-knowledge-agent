package com.enterprise.knowledge.rag;

// 引入 AI 模型客户端、配置、日志实体、枚举、重排器、仓库、安全上下文和 Spring 服务事务注解
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.dto.AiDtos.AiEmbeddingResponse;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.RetrievalLog;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.rag.LexicalScorer.LexicalResult;
import com.enterprise.knowledge.rag.Reranker.RankedCandidate;
import com.enterprise.knowledge.rag.dto.RagDtos.*;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.RetrievalLogRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

// 混合检索总指挥服务：把“向量语义搜 + 关键词 BM25 搜 + RRF 倒数排名融合 + 决赛重排 + 证据可信度判定”串成一条完整流水线
@Service
public class HybridRetrievalService {

    // 负责按语义向量找相似切片的向量仓库
    private final VectorStore vectorStore;
    // 负责按关键词词频算 BM25 得分的词法打分器
    private final LexicalScorer lexicalScorer;
    // 负责给中文提问补上英文同义词的双语扩展器
    private final BilingualQueryExpander queryExpander;
    // 负责复审并加权标题匹配度的重排器
    private final Reranker reranker;
    // 负责把用户问题转成向量的 AI 模型客户端
    private final AiModelClient aiModelClient;
    // 负责记录每次向量化消耗的用量账房服务
    private final AiUsageService aiUsageService;
    // 负责按权限读取轻量级知识切片的数据库仓库
    private final DocumentChunkRepository chunkRepository;
    // 负责把每次检索过程存进审计日志表的仓库
    private final RetrievalLogRepository retrievalLogRepository;
    // 负责做多租户隔离与角色权限检查的门禁服务
    private final AccessControlService accessControl;
    // 存放默认 topK、RRF 常数和防幻觉置信度阈值的配置类
    private final AppProperties appProperties;
    // JSON 序列化小工具，用来把命中切片 ID 列表存进日志
    private final JsonUtils jsonUtils;

    // 构造函数：一次性装配好混合检索流水线所需的全部零件
    public HybridRetrievalService(VectorStore vectorStore,
                                  LexicalScorer lexicalScorer,
                                  BilingualQueryExpander queryExpander,
                                  Reranker reranker,
                                  AiModelClient aiModelClient,
                                  AiUsageService aiUsageService,
                                  DocumentChunkRepository chunkRepository,
                                  RetrievalLogRepository retrievalLogRepository,
                                  AccessControlService accessControl,
                                  AppProperties appProperties,
                                  JsonUtils jsonUtils) {
        // 保存向量库引用
        this.vectorStore = vectorStore;
        // 保存词法打分器引用
        this.lexicalScorer = lexicalScorer;
        // 保存双语扩展器引用
        this.queryExpander = queryExpander;
        // 保存重排器引用
        this.reranker = reranker;
        // 保存 AI 客户端引用
        this.aiModelClient = aiModelClient;
        // 保存 AI 用量记账服务引用
        this.aiUsageService = aiUsageService;
        // 保存切片仓库引用
        this.chunkRepository = chunkRepository;
        // 保存检索审计日志仓库引用
        this.retrievalLogRepository = retrievalLogRepository;
        // 保存权限门禁服务引用
        this.accessControl = accessControl;
        // 保存应用配置引用
        this.appProperties = appProperties;
        // 保存 JSON 工具引用
        this.jsonUtils = jsonUtils;
    }

    // 检索流水线的完整成果包：包含搜索结果、编号引用卡片、是否有足够证据（grounded）以及最高分和覆盖率
    public record RetrievalOutcome(
            // 返回给前端展示的标准搜索结果对象
            KnowledgeSearchResponse searchResponse,
            // 已经按 [1]、[2] 编好号的溯源引用卡片清单
            List<CitationDto> citations,
            // 证据是否足够扎实可以放心回答（false 代表应该拒答防幻觉）
            boolean grounded,
            // 第一名命中切片的综合得分
            double topScore,
            // 前几名切片里的最高关键词覆盖率
            double maxTermCoverage
    ) {}

    // 给“知识检索测试页”调用的直接搜索入口，默认记入审计日志
    @Transactional
    public KnowledgeSearchResponse search(UserPrincipal principal, KnowledgeSearchRequest request) {
        // 调用核心检索流水线，并取出其中的搜索响应体返回
        return retrieve(
                principal, request.query(), request.mode(), request.topK(),
                request.category(), request.accessLevel(), null, request.workspaceId(), true
        ).searchResponse();
    }

    // 重载入口 1：默认单租户范围且记录审计日志（供常规对话和工具调用）
    @Transactional
    public RetrievalOutcome retrieve(UserPrincipal principal,
                                     String query,
                                     RetrievalMode requestedMode,
                                     Integer requestedTopK,
                                     String category,
                                     DocumentAccessLevel requestedAccessFilter,
                                     UUID conversationId) {
        // 转发给完整参数版本
        return retrieve(principal, query, requestedMode, requestedTopK, category, requestedAccessFilter, conversationId, null, true);
    }

    // 重载入口 2：允许关闭写审计日志（例如自动化评测用临时租户跑分时避免触发外键冲突）
    @Transactional
    public RetrievalOutcome retrieve(UserPrincipal principal,
                                     String query,
                                     RetrievalMode requestedMode,
                                     Integer requestedTopK,
                                     String category,
                                     DocumentAccessLevel requestedAccessFilter,
                                     UUID conversationId,
                                     boolean recordAuditLogs) {
        // 转发给完整参数版本
        return retrieve(principal, query, requestedMode, requestedTopK, category, requestedAccessFilter, conversationId, null, recordAuditLogs);
    }

    // 核心混合检索全流程：权限预过滤 -> 双语扩展 -> 向量检索 -> BM25 关键词检索 -> RRF 融合 -> 重排 -> 可信度判断
    @Transactional
    public RetrievalOutcome retrieve(UserPrincipal principal,
                                     String query,
                                     RetrievalMode requestedMode,
                                     Integer requestedTopK,
                                     String category,
                                     DocumentAccessLevel requestedAccessFilter,
                                     UUID conversationId,
                                     UUID requestedWorkspaceId,
                                     boolean recordAuditLogs) {
        // 记下检索开始时间，最后用来统计毫秒耗时
        long start = System.currentTimeMillis();
        // 没指定检索模式时默认用最强的 HYBRID 混合检索
        RetrievalMode mode = requestedMode != null ? requestedMode : RetrievalMode.HYBRID;
        // 把返回条数限制在 1 到 20 之间，没填就取配置里的默认值
        int topK = requestedTopK != null ? Math.max(1, Math.min(20, requestedTopK)) : appProperties.getRag().getDefaultTopK();
        // 整理分类过滤词，空字符串统一变成 null
        String normalizedCategory = (category == null || category.isBlank()) ? null : category.trim();

        // 强制门禁第一关：先算清当前用户能查哪个公司（普通员工企图跨租户直接 403 拦下）以及能看哪些密级
        UUID scopeWs = accessControl.resolveTargetWorkspaceScope(principal, requestedWorkspaceId);
        // 结合用户角色与前端筛选项，算出最终允许读取的文档权限集合
        Set<DocumentAccessLevel> allowedAccessLevels = accessControl.resolveAllowedAccessLevels(principal, requestedAccessFilter);

        // 中英双语增强：帮中文提问自动补齐常见企业制度英文同义词（不改动用户看到的原问题）
        List<String> englishAliases = queryExpander.expandEnglishAliases(query);
        // 拼出用于算向量的增强版提问文本
        String expandedQuery = queryExpander.buildExpandedEmbeddingText(query, englishAliases);

        // 第一路评委：向量语义检索（仅在 HYBRID 或 VECTOR 模式下运行）
        Map<UUID, Double> vectorScoreByChunk = new HashMap<>();
        // 记录每块切片在向量榜单上的名次（1 表示第一名）
        Map<UUID, Integer> vectorRankByChunk = new HashMap<>();
        // 顺手收集向量搜回来的切片视图，供纯 pgvector 模式直接复用
        List<ChunkLexicalProjection> vectorHitProjections = new ArrayList<>();
        // 需要向量路时，先把问题变成向量再去向量库里找最接近的切片
        if (mode == RetrievalMode.HYBRID || mode == RetrievalMode.VECTOR) {
            // 调用 AI 向量模型把增强问题算成数字向量
            AiEmbeddingResponse embResp = aiModelClient.embed(List.of(expandedQuery));
            // 需要审计时，把这次查询向量化的 Token 消耗记进账单表
            if (recordAuditLogs) {
                // 记录 QUERY_EMBEDDING 用量日志
                aiUsageService.recordUsage(
                        principal.workspaceId(), principal.userId(), null, "QUERY_EMBEDDING",
                        embResp.provider(), embResp.model(), embResp.usage(), embResp.latencyMs(), true, null);
            }

            // 确认拿到了有效向量后，去向量库里按权限拉出足够多候选（至少 25 条）参加后续融合
            if (!embResp.embeddings().isEmpty()) {
                // 执行带租户与密级过滤的向量相似度搜索
                List<VectorStore.ScoredChunk> vectorHits = vectorStore.searchSimilar(
                        scopeWs, allowedAccessLevels, normalizedCategory,
                        embResp.embeddings().get(0), Math.max(topK * 4, 25));
                // 把向量榜里的每一名记进得分表和名次表
                for (int i = 0; i < vectorHits.size(); i++) {
                    // 取出第 i+1 名向量命中项
                    VectorStore.ScoredChunk hit = vectorHits.get(i);
                    // 记录非负的余弦相似度分（保留 4 位小数）
                    vectorScoreByChunk.put(hit.chunkId(), round4(Math.max(0.0, hit.similarity())));
                    // 记录它在向量榜上的名次（从 1 开始）
                    vectorRankByChunk.put(hit.chunkId(), i + 1);
                    // 如果附带了切片投影就收下来
                    if (hit.chunk() != null) {
                        // 加入向量命中投影列表
                        vectorHitProjections.add(hit.chunk());
                    }
                }
            }
        }

        // 加载当前用户有权查看的轻量级知识切片列表（完全不加载沉重的 embedding_json 省内存！）
        List<ChunkLexicalProjection> permittedChunks;
        // 纯向量 + pgvector 模式下直接复用数据库刚排好的命中切片，无需全量拉库
        if (mode == RetrievalMode.VECTOR && "pgvector".equals(vectorStore.mode())) {
            // 直接使用 pgvector 返回的切片视图
            permittedChunks = vectorHitProjections;
        } else if (scopeWs == null) {
            // 全球管理员跨企业模式：查全园区所有已就绪且有权看的轻量切片
            permittedChunks = normalizedCategory == null
                    ? chunkRepository.findAllReadyPermittedChunkProjectionsGlobal(allowedAccessLevels)
                    : chunkRepository.findAllReadyPermittedChunkProjectionsGlobalByCategory(
                            allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        } else {
            // 普通公司隔离模式：严格只查本租户已就绪且有权看的轻量切片
            permittedChunks = normalizedCategory == null
                    ? chunkRepository.findReadyPermittedChunkProjections(scopeWs, allowedAccessLevels)
                    : chunkRepository.findReadyPermittedChunkProjectionsByCategory(
                            scopeWs, allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));
        }

        // 如果权限过滤后压根一块切片都没有，记完审计日志直接诚实返回无证据结果
        if (permittedChunks.isEmpty()) {
            // 计算耗时
            long latency = System.currentTimeMillis() - start;
            // 按需写入检索审计日志
            if (recordAuditLogs) {
                // 记录 0 命中且 grounded=false 的日志
                persistRetrievalLog(principal, conversationId, query, mode, normalizedCategory, topK, 0, 0.0, false, latency, List.of());
            }
            // 组装空搜索响应
            KnowledgeSearchResponse emptyResp = new KnowledgeSearchResponse(query, mode, latency, 0, List.of());
            // 返回无证据状态
            return new RetrievalOutcome(emptyResp, List.of(), false, 0.0, 0.0);
        }

        // 第二路评委：BM25 关键词检索（顺带用上英文扩展别名，帮中文问题精准打中英文文档）
        Map<UUID, LexicalResult> lexicalMap = lexicalScorer.scoreAll(query, englishAliases, permittedChunks);
        // 记录每块切片在关键词榜单上的名次
        Map<UUID, Integer> keywordRankByChunk = new HashMap<>();
        // 在 HYBRID 或 KEYWORD 模式下，给所有关键词有得分的切片排座次
        if (mode == RetrievalMode.HYBRID || mode == RetrievalMode.KEYWORD) {
            // 过滤掉 0 分项并按 BM25 得分从高到低排序
            List<LexicalResult> sortedLex = lexicalMap.values().stream()
                    .filter(r -> r.bm25Normalized() > 0.0)
                    .sorted((a, b) -> Double.compare(b.bm25Normalized(), a.bm25Normalized()))
                    .toList();
            // 把名次（1, 2, 3...）记进关键词排名表
            for (int i = 0; i < sortedLex.size(); i++) {
                // 写入当前切片的关键词榜单名次
                keywordRankByChunk.put(sortedLex.get(i).chunk().id(), i + 1);
            }
        }

        // 第三步：RRF（倒数排名融合）—— 用 1 / (k + 名次) 把向量榜和关键词榜公平合二为一！
        int rrfK = Math.max(1, appProperties.getRag().getRrfK());
        // 准备候选池装所有入围复审的切片
        List<RankedCandidate> candidates = new ArrayList<>();
        // 遍历所有有权访问的切片计算 RRF 融合分
        for (ChunkLexicalProjection chunk : permittedChunks) {
            // 取出切片 ID
            UUID cid = chunk.id();
            // 拿到它的向量语义分（没上榜就是 0）
            double vScore = vectorScoreByChunk.getOrDefault(cid, 0.0);
            // 拿到它的词法打分详情
            LexicalResult lex = lexicalMap.getOrDefault(cid, new LexicalResult(chunk, 0.0, 0.0, 0));
            // 取出它的归一化 BM25 关键词分
            double kScore = lex.bm25Normalized();

            // 初始化当前切片的 RRF 总分
            double rrf = 0.0;
            // 查询它在向量榜的名次
            Integer vRank = vectorRankByChunk.get(cid);
            // 查询它在关键词榜的名次
            Integer kRank = keywordRankByChunk.get(cid);
            // 根据用户选择的检索模式决定如何累加 RRF 分
            if (mode == RetrievalMode.VECTOR) {
                // 纯向量模式下没上向量榜直接淘汰
                if (vRank == null) continue;
                // 计算单路向量 RRF 分
                rrf = 1.0 / (rrfK + vRank);
            } else if (mode == RetrievalMode.KEYWORD) {
                // 纯关键词模式下没上关键词榜直接淘汰
                if (kRank == null) continue;
                // 计算单路关键词 RRF 分
                rrf = 1.0 / (rrfK + kRank);
            } else {
                // 混合模式下两边上榜都能加分，两榜同时靠前得分最高
                if (vRank != null) rrf += 1.0 / (rrfK + vRank);
                // 累加关键词榜的倒数排名分
                if (kRank != null) rrf += 1.0 / (rrfK + kRank);
                // 两边都没上榜的切片直接淘汰
                if (rrf == 0.0) continue;
            }

            // 算出进入重排前的初始综合分
            double initialFinal = mode == RetrievalMode.VECTOR ? vScore
                    : mode == RetrievalMode.KEYWORD ? kScore
                    : round4(0.5 * vScore + 0.5 * kScore);

            // 把切片打包成候选对象送进下一轮决赛重排
            candidates.add(new RankedCandidate(
                    chunk, vScore, kScore, round4(rrf), lex.termCoverage(), lex.matchedDistinctTerms(), initialFinal));
        }

        // 第四步：决赛重排——混合模式走标题加权重排器，单路模式直接按对应单路分排序
        List<RankedCandidate> ranked;
        // 判断当前模式并选择排序策略
        if (mode == RetrievalMode.HYBRID) {
            // 调用可插拔重排器结合标题贴合度和覆盖率重新洗牌
            ranked = reranker.rerank(query, candidates);
        } else if (mode == RetrievalMode.VECTOR) {
            // 纯向量模式直接按向量相似度从高到低排
            ranked = candidates.stream()
                    .sorted((a, b) -> Double.compare(b.vectorScore(), a.vectorScore()))
                    .toList();
        } else {
            // 纯关键词模式直接按关键词 BM25 分从高到低排
            ranked = candidates.stream()
                    .sorted((a, b) -> Double.compare(b.keywordScore(), a.keywordScore()))
                    .toList();
        }

        // 过滤掉几乎为 0 的噪声结果，只留下最靠前的 topK 条优胜切片
        List<RankedCandidate> topHits = ranked.stream()
                .filter(c -> c.finalScore() > 0.01)
                .limit(topK)
                .toList();

        // 准备返回给前端展示的切片详情列表和 [1][2] 引用卡片列表
        List<RetrievedChunkDto> resultDtos = new ArrayList<>(topHits.size());
        // 准备引用名片清单
        List<CitationDto> citations = new ArrayList<>(topHits.size());
        // 引用角标从 [1] 开始递增
        int citeIdx = 1;
        // 组装结果的同时再做一道纵深防御租户和权限二次复检，确保绝对零越权泄露
        for (RankedCandidate hit : topHits) {
            // 取出命中的切片视图
            ChunkLexicalProjection chunk = hit.chunk();
            // 纵深防御双保险：万一出现租户不符或权限不够的切片立刻拦掉
            if ((scopeWs != null && !chunk.workspaceId().equals(scopeWs)) || !principal.canAccess(chunk.accessLevel())) {
                // 跳过越权切片
                continue;
            }
            // 从原文截出最多 260 字的单行预览摘要
            String snippet = buildSnippet(chunk.content(), 260);
            // 封装完整检索命中卡片（含四项得分明细）
            resultDtos.add(new RetrievedChunkDto(
                    chunk.id(),
                    chunk.documentId(),
                    chunk.workspaceId(),
                    chunk.workspaceName(),
                    chunk.documentTitle(),
                    chunk.fileName(),
                    chunk.accessLevel(),
                    chunk.category(),
                    chunk.pageNumber(),
                    chunk.sectionTitle(),
                    chunk.paragraphIndex(),
                    chunk.chunkIndex(),
                    chunk.content(),
                    snippet,
                    hit.vectorScore(),
                    hit.keywordScore(),
                    hit.rrfScore(),
                    hit.finalScore()
            ));
            // 封装对应的 [citeIdx] 溯源引用卡片
            citations.add(new CitationDto(
                    citeIdx++,
                    chunk.id(),
                    chunk.documentId(),
                    chunk.workspaceId(),
                    chunk.workspaceName(),
                    chunk.documentTitle(),
                    chunk.fileName(),
                    chunk.pageNumber(),
                    chunk.sectionTitle(),
                    snippet,
                    hit.finalScore(),
                    chunk.accessLevel()
            ));
        }

        // 提取第一名得分，以及前三名中的最大关键词覆盖率和最大命中词数，用来判定有没有真凭实据
        double topScore = topHits.isEmpty() ? 0.0 : topHits.get(0).finalScore();
        // 前三名最高关键词覆盖率
        double maxCoverage = topHits.stream().limit(3).mapToDouble(RankedCandidate::termCoverage).max().orElse(0.0);
        // 前三名最多命中了几个不同的核心词
        int maxMatched = topHits.stream().limit(3).mapToInt(RankedCandidate::matchedTerms).max().orElse(0);
        // 统计用户原问题本身有几个核心关键词
        List<String> distinctiveTerms = lexicalScorer.extractDistinctiveTerms(query);

        // 读取配置里的最低可信度门槛，综合判定本轮检索是否“有据可查（grounded）”
        double minConfidence = appProperties.getRag().getMinConfidenceScore();
        // 运行防幻觉证据判定逻辑
        boolean grounded = evaluateGroundedness(topHits, topScore, maxCoverage, maxMatched, distinctiveTerms.size(), minConfidence);

        // 计算整个检索流水线的总耗时
        long latency = System.currentTimeMillis() - start;
        // 收集所有命中切片 ID 准备写入检索审计日志
        List<UUID> chunkIds = resultDtos.stream().map(RetrievedChunkDto::chunkId).toList();
        // 开启审计时把这次检索全过程落库留痕
        if (recordAuditLogs) {
            // 持久化检索审计记录
            persistRetrievalLog(principal, conversationId, query, mode, normalizedCategory, topK,
                    resultDtos.size(), topScore, grounded, latency, chunkIds);
        }

        // 打包搜索响应对象
        KnowledgeSearchResponse response = new KnowledgeSearchResponse(
                query, mode, latency, resultDtos.size(), resultDtos);
        // 只有 grounded=true 时才附上引用卡片，否则返回空引用通知上层准备诚实拒答
        return new RetrievalOutcome(response, grounded ? citations : List.of(), grounded, topScore, maxCoverage);
    }

    // 防幻觉总裁判：不仅看第一名分数是否过线，还要看核心关键词有没有真正对上，防止胡乱强行沾边
    private boolean evaluateGroundedness(List<RankedCandidate> topHits,
                                         double topScore,
                                         double maxCoverage,
                                         int maxMatched,
                                         int queryTermCount,
                                         double minConfidence) {
        // 没命中结果，或第一名分数连最低门槛都没过，直接判无依据
        if (topHits.isEmpty() || topScore < minConfidence) {
            // 判定为缺乏依据
            return false;
        }
        // 问题太短抽不出特定词时，只要综合分过门槛就通过
        if (queryTermCount == 0) {
            // 按最低置信度判断
            return topScore >= minConfidence;
        }
        // 短问题（1~2 个核心词）要求至少命中 1 个核心词且分数达标
        if (queryTermCount <= 2) {
            // 需同时满足词命中和分数过线
            return maxMatched >= 1 && topScore >= minConfidence;
        }
        // 长问题（3 个及以上核心词）要求至少命中 2 词且覆盖率 >=25%，或者单靠覆盖率达到 34% 以上
        return (maxMatched >= 2 && maxCoverage >= 0.25) || (maxCoverage >= 0.34);
    }

    // 把本次检索的条件、命中数、最高分、是否有据以及耗时写进 retrieval_logs 审计表
    private void persistRetrievalLog(UserPrincipal principal,
                                     UUID conversationId,
                                     String query,
                                     RetrievalMode mode,
                                     String categoryFilter,
                                     int topK,
                                     int resultCount,
                                     double topScore,
                                     boolean grounded,
                                     long latencyMs,
                                     List<UUID> chunkIds) {
        // 创建一条新的检索日志实体
        RetrievalLog log = new RetrievalLog();
        // 绑定发起检索用户的公司租户 ID
        log.setWorkspaceId(principal.workspaceId());
        // 绑定发起检索的用户 ID
        log.setUserId(principal.userId());
        // 关联所属会话 ID（如果是从搜索测试页触发则为空）
        log.setConversationId(conversationId);
        // 保存原始查询问题
        log.setQueryText(query);
        // 保存使用的检索模式
        log.setRetrievalMode(mode);
        // 保存分类过滤条件
        log.setCategoryFilter(categoryFilter);
        // 保存请求的返回条数上限
        log.setTopK(topK);
        // 保存实际返回的命中条数
        log.setResultCount(resultCount);
        // 保存第一名的得分
        log.setTopScore(topScore);
        // 保存是否通过防幻觉证据判定
        log.setGrounded(grounded);
        // 保存整个检索耗时毫秒数
        log.setLatencyMs(latencyMs);
        // 把命中的所有切片 ID 列表转成 JSON 存起来方便事后溯源
        log.setRetrievedChunkIdsJson(jsonUtils.toJson(chunkIds));
        // 写入数据库保存
        retrievalLogRepository.save(log);
    }

    // 把多行切片正文压成干净的单行预览摘录，超出长度就截断补省略号
    private String buildSnippet(String content, int maxLen) {
        // 空内容返回空串
        if (content == null) return "";
        // 把连续换行和多个空格折叠成单个空格
        String oneLine = content.replaceAll("\\s+", " ").trim();
        // 没超长直接返回，超长截断加省略号
        return oneLine.length() <= maxLen ? oneLine : oneLine.substring(0, maxLen) + "...";
    }

    // 保留 4 位小数的小工具
    private double round4(double v) {
        // 四舍五入到小数点后四位
        return Math.round(v * 10000.0) / 10000.0;
    }
}