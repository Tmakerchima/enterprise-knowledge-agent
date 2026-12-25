package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.dto.AiDtos.AiEmbeddingResponse;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.entity.RetrievalLog;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.rag.LexicalScorer.LexicalResult;
import com.enterprise.knowledge.rag.Reranker.RankedCandidate;
import com.enterprise.knowledge.rag.dto.RagDtos.*;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.enterprise.knowledge.repository.RetrievalLogRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class HybridRetrievalService {

    private final VectorStore vectorStore;
    private final LexicalScorer lexicalScorer;
    private final Reranker reranker;
    private final AiModelClient aiModelClient;
    private final AiUsageService aiUsageService;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentRepository documentRepository;
    private final RetrievalLogRepository retrievalLogRepository;
    private final AccessControlService accessControl;
    private final AppProperties appProperties;
    private final JsonUtils jsonUtils;

    public HybridRetrievalService(VectorStore vectorStore,
                                  LexicalScorer lexicalScorer,
                                  Reranker reranker,
                                  AiModelClient aiModelClient,
                                  AiUsageService aiUsageService,
                                  DocumentChunkRepository chunkRepository,
                                  DocumentRepository documentRepository,
                                  RetrievalLogRepository retrievalLogRepository,
                                  AccessControlService accessControl,
                                  AppProperties appProperties,
                                  JsonUtils jsonUtils) {
        this.vectorStore = vectorStore;
        this.lexicalScorer = lexicalScorer;
        this.reranker = reranker;
        this.aiModelClient = aiModelClient;
        this.aiUsageService = aiUsageService;
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
        this.retrievalLogRepository = retrievalLogRepository;
        this.accessControl = accessControl;
        this.appProperties = appProperties;
        this.jsonUtils = jsonUtils;
    }

    public record RetrievalOutcome(
            KnowledgeSearchResponse searchResponse,
            List<CitationDto> citations,
            boolean grounded,
            double topScore,
            double maxTermCoverage
    ) {}

    @Transactional
    public KnowledgeSearchResponse search(UserPrincipal principal, KnowledgeSearchRequest request) {
        return retrieve(principal, request.query(), request.mode(), request.topK(), request.category(), request.accessLevel(), null)
                .searchResponse();
    }

    @Transactional
    public RetrievalOutcome retrieve(UserPrincipal principal,
                                     String query,
                                     RetrievalMode requestedMode,
                                     Integer requestedTopK,
                                     String category,
                                     DocumentAccessLevel requestedAccessFilter,
                                     UUID conversationId) {
        return retrieve(principal, query, requestedMode, requestedTopK, category, requestedAccessFilter, conversationId, true);
    }

    @Transactional
    public RetrievalOutcome retrieve(UserPrincipal principal,
                                     String query,
                                     RetrievalMode requestedMode,
                                     Integer requestedTopK,
                                     String category,
                                     DocumentAccessLevel requestedAccessFilter,
                                     UUID conversationId,
                                     boolean recordAuditLogs) {
        long start = System.currentTimeMillis();
        RetrievalMode mode = requestedMode != null ? requestedMode : RetrievalMode.HYBRID;
        int topK = requestedTopK != null ? Math.max(1, Math.min(20, requestedTopK)) : appProperties.getRag().getDefaultTopK();
        String normalizedCategory = (category == null || category.isBlank()) ? null : category.trim();

        // Mandatory tenant + RBAC pre-filtering!
        Set<DocumentAccessLevel> allowedAccessLevels = accessControl.resolveAllowedAccessLevels(principal, requestedAccessFilter);
        List<DocumentChunk> permittedChunks = normalizedCategory == null
                ? chunkRepository.findReadyPermittedChunks(principal.workspaceId(), allowedAccessLevels)
                : chunkRepository.findReadyPermittedChunksByCategory(
                        principal.workspaceId(), allowedAccessLevels, normalizedCategory.toLowerCase(Locale.ROOT));

        if (permittedChunks.isEmpty()) {
            long latency = System.currentTimeMillis() - start;
            if (recordAuditLogs) {
                persistRetrievalLog(principal, conversationId, query, mode, normalizedCategory, topK, 0, 0.0, false, latency, List.of());
            }
            KnowledgeSearchResponse emptyResp = new KnowledgeSearchResponse(query, mode, latency, 0, List.of());
            return new RetrievalOutcome(emptyResp, List.of(), false, 0.0, 0.0);
        }

        // 1. Vector retrieval (if HYBRID or VECTOR)
        Map<UUID, Double> vectorScoreByChunk = new HashMap<>();
        Map<UUID, Integer> vectorRankByChunk = new HashMap<>();
        if (mode == RetrievalMode.HYBRID || mode == RetrievalMode.VECTOR) {
            AiEmbeddingResponse embResp = aiModelClient.embed(List.of(query));
            if (recordAuditLogs) {
                aiUsageService.recordUsage(
                        principal.workspaceId(), principal.userId(), null, "QUERY_EMBEDDING",
                        embResp.provider(), embResp.model(), embResp.usage(), embResp.latencyMs(), true, null);
            }

            if (!embResp.embeddings().isEmpty()) {
                List<VectorStore.ScoredChunk> vectorHits = vectorStore.searchSimilar(
                        principal.workspaceId(), allowedAccessLevels, normalizedCategory,
                        embResp.embeddings().get(0), Math.max(topK * 4, 25));
                for (int i = 0; i < vectorHits.size(); i++) {
                    VectorStore.ScoredChunk hit = vectorHits.get(i);
                    vectorScoreByChunk.put(hit.chunk().getId(), round4(Math.max(0.0, hit.similarity())));
                    vectorRankByChunk.put(hit.chunk().getId(), i + 1);
                }
            }
        }

        // 2. Keyword BM25 retrieval (always computed for coverage calibration & KEYWORD/HYBRID scoring)
        Map<UUID, LexicalResult> lexicalMap = lexicalScorer.scoreAll(query, permittedChunks);
        Map<UUID, Integer> keywordRankByChunk = new HashMap<>();
        if (mode == RetrievalMode.HYBRID || mode == RetrievalMode.KEYWORD) {
            List<LexicalResult> sortedLex = lexicalMap.values().stream()
                    .filter(r -> r.bm25Normalized() > 0.0)
                    .sorted((a, b) -> Double.compare(b.bm25Normalized(), a.bm25Normalized()))
                    .toList();
            for (int i = 0; i < sortedLex.size(); i++) {
                keywordRankByChunk.put(sortedLex.get(i).chunk().getId(), i + 1);
            }
        }

        // 3. Reciprocal Rank Fusion (RRF)
        int rrfK = Math.max(1, appProperties.getRag().getRrfK());
        List<RankedCandidate> candidates = new ArrayList<>();
        for (DocumentChunk chunk : permittedChunks) {
            UUID cid = chunk.getId();
            double vScore = vectorScoreByChunk.getOrDefault(cid, 0.0);
            LexicalResult lex = lexicalMap.getOrDefault(cid, new LexicalResult(chunk, 0.0, 0.0, 0));
            double kScore = lex.bm25Normalized();

            double rrf = 0.0;
            Integer vRank = vectorRankByChunk.get(cid);
            Integer kRank = keywordRankByChunk.get(cid);
            if (mode == RetrievalMode.VECTOR) {
                if (vRank == null) continue;
                rrf = 1.0 / (rrfK + vRank);
            } else if (mode == RetrievalMode.KEYWORD) {
                if (kRank == null) continue;
                rrf = 1.0 / (rrfK + kRank);
            } else {
                if (vRank != null) rrf += 1.0 / (rrfK + vRank);
                if (kRank != null) rrf += 1.0 / (rrfK + kRank);
                if (rrf == 0.0) continue;
            }

            double initialFinal = mode == RetrievalMode.VECTOR ? vScore
                    : mode == RetrievalMode.KEYWORD ? kScore
                    : round4(0.5 * vScore + 0.5 * kScore);

            candidates.add(new RankedCandidate(
                    chunk, vScore, kScore, round4(rrf), lex.termCoverage(), lex.matchedDistinctTerms(), initialFinal));
        }

        // 4. Reranking (in HYBRID mode, use pluggable Reranker; in VECTOR/KEYWORD preserve pure mode order)
        List<RankedCandidate> ranked;
        if (mode == RetrievalMode.HYBRID) {
            ranked = reranker.rerank(query, candidates);
        } else if (mode == RetrievalMode.VECTOR) {
            ranked = candidates.stream()
                    .sorted((a, b) -> Double.compare(b.vectorScore(), a.vectorScore()))
                    .toList();
        } else {
            ranked = candidates.stream()
                    .sorted((a, b) -> Double.compare(b.keywordScore(), a.keywordScore()))
                    .toList();
        }

        // Keep topK positive-scoring hits
        List<RankedCandidate> topHits = ranked.stream()
                .filter(c -> c.finalScore() > 0.01)
                .limit(topK)
                .toList();

        // Hydrate document metadata (strictly workspace-scoped)
        Set<UUID> docIds = topHits.stream().map(c -> c.chunk().getDocumentId()).collect(Collectors.toSet());
        Map<UUID, Document> docById = documentRepository.findAllById(docIds).stream()
                .filter(d -> d.getWorkspaceId().equals(principal.workspaceId()))
                .collect(Collectors.toMap(Document::getId, d -> d, (a, b) -> a));

        List<RetrievedChunkDto> resultDtos = new ArrayList<>();
        List<CitationDto> citations = new ArrayList<>();
        int citeIdx = 1;
        for (RankedCandidate hit : topHits) {
            Document doc = docById.get(hit.chunk().getDocumentId());
            if (doc == null || !principal.canAccess(doc.getAccessLevel())) {
                continue;
            }
            String snippet = buildSnippet(hit.chunk().getContent(), 260);
            resultDtos.add(new RetrievedChunkDto(
                    hit.chunk().getId(),
                    doc.getId(),
                    doc.getTitle(),
                    doc.getFileName(),
                    doc.getAccessLevel(),
                    doc.getCategory(),
                    hit.chunk().getPageNumber(),
                    hit.chunk().getSectionTitle(),
                    hit.chunk().getParagraphIndex(),
                    hit.chunk().getChunkIndex(),
                    hit.chunk().getContent(),
                    snippet,
                    hit.vectorScore(),
                    hit.keywordScore(),
                    hit.rrfScore(),
                    hit.finalScore()
            ));
            citations.add(new CitationDto(
                    citeIdx++,
                    hit.chunk().getId(),
                    doc.getId(),
                    doc.getTitle(),
                    doc.getFileName(),
                    hit.chunk().getPageNumber(),
                    hit.chunk().getSectionTitle(),
                    snippet,
                    hit.finalScore(),
                    doc.getAccessLevel()
            ));
        }

        double topScore = topHits.isEmpty() ? 0.0 : topHits.get(0).finalScore();
        double maxCoverage = topHits.stream().limit(3).mapToDouble(RankedCandidate::termCoverage).max().orElse(0.0);
        int maxMatched = topHits.stream().limit(3).mapToInt(RankedCandidate::matchedTerms).max().orElse(0);
        List<String> distinctiveTerms = lexicalScorer.extractDistinctiveTerms(query);

        // Groundedness confidence gate (prevents hallucinations on unanswerable or RBAC-excluded queries!)
        double minConfidence = appProperties.getRag().getMinConfidenceScore();
        boolean grounded = evaluateGroundedness(topHits, topScore, maxCoverage, maxMatched, distinctiveTerms.size(), minConfidence);

        long latency = System.currentTimeMillis() - start;
        List<UUID> chunkIds = resultDtos.stream().map(RetrievedChunkDto::chunkId).toList();
        if (recordAuditLogs) {
            persistRetrievalLog(principal, conversationId, query, mode, normalizedCategory, topK,
                    resultDtos.size(), topScore, grounded, latency, chunkIds);
        }

        KnowledgeSearchResponse response = new KnowledgeSearchResponse(
                query, mode, latency, resultDtos.size(), resultDtos);
        return new RetrievalOutcome(response, grounded ? citations : List.of(), grounded, topScore, maxCoverage);
    }

    private boolean evaluateGroundedness(List<RankedCandidate> topHits,
                                         double topScore,
                                         double maxCoverage,
                                         int maxMatched,
                                         int queryTermCount,
                                         double minConfidence) {
        if (topHits.isEmpty() || topScore < minConfidence) {
            return false;
        }
        if (queryTermCount == 0) {
            return topScore >= minConfidence;
        }
        if (queryTermCount <= 2) {
            return maxMatched >= 1 && topScore >= minConfidence;
        }
        // Require at least 2 matched distinctive concepts AND meaningful concept coverage across top hits
        // (or strong single-chunk coverage >= 0.30)
        return (maxMatched >= 2 && maxCoverage >= 0.25) || (maxCoverage >= 0.34);
    }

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
        RetrievalLog log = new RetrievalLog();
        log.setWorkspaceId(principal.workspaceId());
        log.setUserId(principal.userId());
        log.setConversationId(conversationId);
        log.setQueryText(query);
        log.setRetrievalMode(mode);
        log.setCategoryFilter(categoryFilter);
        log.setTopK(topK);
        log.setResultCount(resultCount);
        log.setTopScore(topScore);
        log.setGrounded(grounded);
        log.setLatencyMs(latencyMs);
        log.setRetrievedChunkIdsJson(jsonUtils.toJson(chunkIds));
        retrievalLogRepository.save(log);
    }

    private String buildSnippet(String content, int maxLen) {
        if (content == null) return "";
        String oneLine = content.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= maxLen ? oneLine : oneLine.substring(0, maxLen) + "...";
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
