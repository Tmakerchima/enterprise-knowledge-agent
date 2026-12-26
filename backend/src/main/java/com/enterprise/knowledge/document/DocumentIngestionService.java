package com.enterprise.knowledge.document;

import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.ai.dto.AiDtos.AiEmbeddingResponse;
import com.enterprise.knowledge.common.util.JsonUtils;
import com.enterprise.knowledge.document.chunker.SemanticTextChunker;
import com.enterprise.knowledge.document.chunker.SemanticTextChunker.TextChunk;
import com.enterprise.knowledge.document.parser.DocumentParserRouter;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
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

import java.util.*;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentStorageService storageService;
    private final DocumentParserRouter parserRouter;
    private final SemanticTextChunker chunker;
    private final AiModelClient aiModelClient;
    private final AiUsageService aiUsageService;
    private final VectorStore vectorStore;
    private final JsonUtils jsonUtils;
    private final TransactionTemplate transactionTemplate;

    public DocumentIngestionService(DocumentRepository documentRepository,
                                    DocumentChunkRepository chunkRepository,
                                    DocumentStorageService storageService,
                                    DocumentParserRouter parserRouter,
                                    SemanticTextChunker chunker,
                                    AiModelClient aiModelClient,
                                    AiUsageService aiUsageService,
                                    VectorStore vectorStore,
                                    JsonUtils jsonUtils,
                                    TransactionTemplate transactionTemplate) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.storageService = storageService;
        this.parserRouter = parserRouter;
        this.chunker = chunker;
        this.aiModelClient = aiModelClient;
        this.aiUsageService = aiUsageService;
        this.vectorStore = vectorStore;
        this.jsonUtils = jsonUtils;
        this.transactionTemplate = transactionTemplate;
    }

    @Async("ingestionTaskExecutor")
    public void ingestAsync(UUID documentId, UUID workspaceId, UUID userId) {
        ingestNow(documentId, workspaceId, userId);
    }

    public void ingestNow(UUID documentId, UUID workspaceId, UUID userId) {
        Optional<Document> docOpt = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId);
        if (docOpt.isEmpty()) {
            log.warn("Document {} not found in workspace {} during ingestion", documentId, workspaceId);
            return;
        }
        Document doc = docOpt.get();

        try {
            // 1. PARSING
            updateStatus(doc, DocumentStatus.PARSING, null);
            byte[] fileBytes = storageService.load(doc.getStoragePath());
            ParsedDocument parsed = parserRouter.parse(doc.getFileExtension(), fileBytes, doc.getFileName());
            if (parsed.sections().isEmpty()) {
                throw new IllegalArgumentException("No readable text content extracted from document");
            }
            doc.setPageCount(parsed.pageCount());

            // 2. CHUNKING
            updateStatus(doc, DocumentStatus.CHUNKING, null);
            List<TextChunk> textChunks = chunker.chunk(parsed);
            if (textChunks.isEmpty()) {
                throw new IllegalArgumentException("Document produced zero indexable text chunks");
            }

            // 3. EMBEDDING (in batches of 64 to keep heap bounded and stay within provider batch limits)
            updateStatus(doc, DocumentStatus.EMBEDDING, null);
            List<String> chunkTexts = textChunks.stream().map(TextChunk::content).toList();
            List<double[]> allEmbeddings = new ArrayList<>(chunkTexts.size());
            String embeddingModel = aiModelClient.embeddingModelName();
            int embedBatchSize = 64;
            for (int start = 0; start < chunkTexts.size(); start += embedBatchSize) {
                int end = Math.min(chunkTexts.size(), start + embedBatchSize);
                List<String> subTexts = chunkTexts.subList(start, end);
                AiEmbeddingResponse embResponse = aiModelClient.embed(subTexts);
                embeddingModel = embResponse.model();
                aiUsageService.recordUsage(
                        workspaceId, userId, null, "EMBEDDING",
                        embResponse.provider(), embResponse.model(),
                        embResponse.usage(), embResponse.latencyMs(), true, null
                );
                allEmbeddings.addAll(embResponse.embeddings());
            }

            if (allEmbeddings.size() != textChunks.size()) {
                throw new IllegalStateException("Embedding count mismatch: expected "
                        + textChunks.size() + " got " + allEmbeddings.size());
            }
            final String resolvedEmbeddingModel = embeddingModel;

            // 4. Persist chunks + embeddings atomically & mark READY
            transactionTemplate.executeWithoutResult(status -> {
                chunkRepository.deleteByWorkspaceIdAndDocumentId(workspaceId, documentId);
                chunkRepository.flush();
                List<DocumentChunk> entities = new ArrayList<>(textChunks.size());
                for (TextChunk tc : textChunks) {
                    DocumentChunk entity = new DocumentChunk();
                    entity.setWorkspaceId(workspaceId);
                    entity.setDocumentId(documentId);
                    entity.setChunkIndex(tc.chunkIndex());
                    entity.setPageNumber(tc.pageNumber());
                    entity.setSectionTitle(tc.sectionTitle());
                    entity.setParagraphIndex(tc.paragraphIndex());
                    entity.setContent(tc.content());
                    entity.setTokenCount(tc.tokenEstimate());
                    entity.setAccessLevel(doc.getAccessLevel());
                    entity.setCategory(doc.getCategory());
                    entity.setEmbeddingModel(resolvedEmbeddingModel);
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("fileName", doc.getFileName());
                    meta.put("documentTitle", doc.getTitle());
                    meta.put("accessLevel", doc.getAccessLevel().name());
                    meta.put("category", doc.getCategory());
                    meta.put("pageNumber", tc.pageNumber());
                    meta.put("sectionTitle", tc.sectionTitle());
                    meta.put("paragraphIndex", tc.paragraphIndex());
                    entity.setMetadataJson(jsonUtils.toJson(meta));
                    entities.add(entity);
                }

                vectorStore.indexChunks(entities, allEmbeddings);

                Document fresh = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId).orElseThrow();
                fresh.setPageCount(parsed.pageCount());
                fresh.setChunkCount(entities.size());
                fresh.setStatus(DocumentStatus.READY);
                fresh.setErrorMessage(null);
                documentRepository.save(fresh);
            });

            log.info("Ingested document '{}' ({}) in workspace {}: {} chunks via {} vector store",
                    doc.getFileName(), documentId, workspaceId, textChunks.size(), vectorStore.mode());
        } catch (Exception ex) {
            log.error("Document ingestion failed for {} ({}): {}", doc.getFileName(), documentId, ex.getMessage(), ex);
            updateStatus(doc, DocumentStatus.FAILED, truncate(ex.getMessage(), 1000));
        }
    }

    private void updateStatus(Document doc, DocumentStatus status, String errorMessage) {
        transactionTemplate.executeWithoutResult(tx -> {
            documentRepository.findByIdAndWorkspaceId(doc.getId(), doc.getWorkspaceId()).ifPresent(fresh -> {
                fresh.setStatus(status);
                fresh.setErrorMessage(errorMessage);
                documentRepository.save(fresh);
            });
        });
    }

    private String truncate(String s, int max) {
        if (s == null) return "Unknown ingestion error";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
