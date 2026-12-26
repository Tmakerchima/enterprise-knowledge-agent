package com.enterprise.knowledge.document;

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

@Service
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final DocumentStorageService storageService;
    private final DocumentParserRouter parserRouter;
    private final DocumentIngestionService ingestionService;
    private final VectorStore vectorStore;
    private final AccessControlService accessControl;

    public DocumentService(DocumentRepository documentRepository,
                           DocumentChunkRepository chunkRepository,
                           UserRepository userRepository,
                           WorkspaceRepository workspaceRepository,
                           DocumentStorageService storageService,
                           DocumentParserRouter parserRouter,
                           DocumentIngestionService ingestionService,
                           VectorStore vectorStore,
                           AccessControlService accessControl) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.userRepository = userRepository;
        this.workspaceRepository = workspaceRepository;
        this.storageService = storageService;
        this.parserRouter = parserRouter;
        this.ingestionService = ingestionService;
        this.vectorStore = vectorStore;
        this.accessControl = accessControl;
    }

    @Transactional
    public DocumentResponse upload(UserPrincipal principal,
                                   MultipartFile file,
                                   String title,
                                   DocumentAccessLevel accessLevel,
                                   String category,
                                   UUID targetWorkspaceId,
                                   boolean synchronous) {
        if (file == null || file.isEmpty()) {
            throw DomainExceptions.badRequest("VALIDATION_ERROR", "Uploaded file must not be empty");
        }
        String originalName = file.getOriginalFilename() == null ? "document.txt" : file.getOriginalFilename().trim();
        String ext = extractExtension(originalName);
        if (!parserRouter.isSupported(ext)) {
            throw DomainExceptions.badRequest("UNSUPPORTED_FILE_TYPE",
                    "Unsupported file type '." + ext + "'. Supported formats: .pdf, .docx, .txt, .md");
        }

        UUID targetWsId = accessControl.resolveWriteWorkspaceId(principal, targetWorkspaceId);
        Workspace targetWs = workspaceRepository.findById(targetWsId)
                .orElseThrow(() -> DomainExceptions.notFound("Target workspace not found"));

        DocumentAccessLevel resolvedAccess = accessLevel != null ? accessLevel : DocumentAccessLevel.ALL_EMPLOYEES;
        if (!principal.canAccess(resolvedAccess)) {
            throw DomainExceptions.forbidden("You cannot upload a document with access level higher than your permission: " + resolvedAccess);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw DomainExceptions.badRequest("VALIDATION_ERROR", "Failed to read uploaded file bytes");
        }

        String contentHash = HashUtils.sha256Hex(bytes);
        Optional<Document> existing = documentRepository.findByWorkspaceIdAndContentHash(targetWsId, contentHash);
        if (existing.isPresent()) {
            Document dup = existing.get();
            if (!principal.canAccess(dup.getAccessLevel())) {
                throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "Identical document content already exists in workspace");
            }
            return DocumentResponse.from(dup, targetWs.getName(), resolveUserName(dup.getUploadedBy()), true);
        }

        UUID docId = UUID.randomUUID();
        String storagePath;
        try {
            storagePath = storageService.save(targetWsId, docId, ext, bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist uploaded file", e);
        }

        String resolvedTitle = (title != null && !title.isBlank()) ? title.trim() : stripExtension(originalName);
        String resolvedCategory = (category != null && !category.isBlank()) ? category.trim().toUpperCase(Locale.ROOT) : "GENERAL";

        Document doc = new Document();
        doc.setId(docId);
        doc.setWorkspaceId(targetWsId);
        doc.setUploadedBy(principal.userId());
        doc.setTitle(resolvedTitle);
        doc.setFileName(originalName);
        doc.setContentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream");
        doc.setFileExtension(ext);
        doc.setFileSize(bytes.length);
        doc.setStoragePath(storagePath);
        doc.setContentHash(contentHash);
        doc.setAccessLevel(resolvedAccess);
        doc.setCategory(resolvedCategory);
        doc.setStatus(DocumentStatus.PENDING);
        doc.setChunkCount(0);
        doc.setPageCount(0);
        doc = documentRepository.save(doc);

        final UUID savedDocId = doc.getId();
        final UUID wsId = targetWsId;
        final UUID userId = principal.userId();

        if (synchronous) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        ingestionService.ingestNow(savedDocId, wsId, userId);
                    }
                });
            } else {
                ingestionService.ingestNow(savedDocId, wsId, userId);
            }
        } else {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        ingestionService.ingestAsync(savedDocId, wsId, userId);
                    }
                });
            } else {
                ingestionService.ingestAsync(savedDocId, wsId, userId);
            }
        }

        return DocumentResponse.from(doc, targetWs.getName(), principal.fullName(), false);
    }

    @Transactional
    public Document createAndIngestSynchronously(UUID workspaceId,
                                                 UUID uploadedBy,
                                                 String fileName,
                                                 String title,
                                                 DocumentAccessLevel accessLevel,
                                                 String category,
                                                 byte[] bytes) throws IOException {
        String ext = extractExtension(fileName);
        String contentHash = HashUtils.sha256Hex(bytes);
        Optional<Document> existing = documentRepository.findByWorkspaceIdAndContentHash(workspaceId, contentHash);
        if (existing.isPresent()) {
            Document doc = existing.get();
            if (doc.getStatus() != DocumentStatus.READY) {
                ingestionService.ingestNow(doc.getId(), workspaceId, uploadedBy);
                return documentRepository.findByIdAndWorkspaceId(doc.getId(), workspaceId).orElse(doc);
            }
            return doc;
        }
        UUID docId = UUID.randomUUID();
        String storagePath = storageService.save(workspaceId, docId, ext, bytes);
        Document doc = new Document();
        doc.setId(docId);
        doc.setWorkspaceId(workspaceId);
        doc.setUploadedBy(uploadedBy);
        doc.setTitle(title != null && !title.isBlank() ? title : stripExtension(fileName));
        doc.setFileName(fileName);
        doc.setContentType("text/markdown");
        doc.setFileExtension(ext);
        doc.setFileSize(bytes.length);
        doc.setStoragePath(storagePath);
        doc.setContentHash(contentHash);
        doc.setAccessLevel(accessLevel);
        doc.setCategory(category != null ? category.toUpperCase(Locale.ROOT) : "GENERAL");
        doc.setStatus(DocumentStatus.PENDING);
        doc = documentRepository.saveAndFlush(doc);
        return doc;
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(UserPrincipal principal,
                                                DocumentStatus statusFilter,
                                                String categoryFilter,
                                                DocumentAccessLevel accessFilter,
                                                String queryFilter,
                                                UUID requestedWorkspaceId) {
        UUID scopeWs = accessControl.resolveTargetWorkspaceScope(principal, requestedWorkspaceId);
        Set<DocumentAccessLevel> allowedLevels = accessControl.resolveAllowedAccessLevels(principal, accessFilter);

        List<Document> docs = (scopeWs == null)
                ? documentRepository.findByAccessLevelInOrderByCreatedAtDesc(allowedLevels)
                : documentRepository.findByWorkspaceIdAndAccessLevelInOrderByCreatedAtDesc(scopeWs, allowedLevels);

        Map<UUID, String> userNames = (scopeWs == null
                ? userRepository.findAllByOrderByCreatedAtAsc()
                : userRepository.findByWorkspaceIdOrderByCreatedAtAsc(scopeWs))
                .stream()
                .collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));

        Map<UUID, String> workspaceNames = workspaceRepository.findAll().stream()
                .collect(Collectors.toMap(Workspace::getId, Workspace::getName, (a, b) -> a));

        String q = queryFilter == null ? null : queryFilter.trim().toLowerCase(Locale.ROOT);
        String cat = categoryFilter == null ? null : categoryFilter.trim().toLowerCase(Locale.ROOT);

        return docs.stream()
                .filter(d -> statusFilter == null || d.getStatus() == statusFilter)
                .filter(d -> cat == null || cat.isEmpty() || d.getCategory().toLowerCase(Locale.ROOT).equals(cat))
                .filter(d -> q == null || q.isEmpty()
                        || d.getTitle().toLowerCase(Locale.ROOT).contains(q)
                        || d.getFileName().toLowerCase(Locale.ROOT).contains(q))
                .map(d -> DocumentResponse.from(
                        d,
                        workspaceNames.getOrDefault(d.getWorkspaceId(), ""),
                        userNames.getOrDefault(d.getUploadedBy(), "Workspace User"),
                        false))
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UserPrincipal principal, UUID documentId) {
        Document doc = findAccessibleDocument(principal, documentId);
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());
        return DocumentResponse.from(
                doc,
                resolveWorkspaceName(doc.getWorkspaceId()),
                resolveUserName(doc.getUploadedBy()),
                false
        );
    }

    @Transactional(readOnly = true)
    public List<DocumentChunkResponse> getDocumentChunks(UserPrincipal principal, UUID documentId, Integer limit, Integer offset) {
        Document doc = findAccessibleDocument(principal, documentId);
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());

        int safeOffset = offset == null ? 0 : Math.max(0, offset);
        int safeLimit = limit == null ? 500 : Math.max(1, Math.min(2000, limit));

        int fetchSize = Math.min(2000, safeOffset + safeLimit);
        var projections = chunkRepository.findDocumentChunkProjections(
                doc.getWorkspaceId(), documentId, PageRequest.of(0, fetchSize));

        if (safeOffset >= projections.size()) {
            return List.of();
        }
        int end = Math.min(projections.size(), safeOffset + safeLimit);
        return projections.subList(safeOffset, end)
                .stream()
                .map(DocumentChunkResponse::fromProjection)
                .toList();
    }

    @Transactional
    public DocumentResponse retryIngestion(UserPrincipal principal, UUID documentId) {
        Document doc = findAccessibleDocument(principal, documentId);
        accessControl.requireDocumentAccess(principal, doc.getAccessLevel());
        doc.setStatus(DocumentStatus.PENDING);
        doc.setErrorMessage(null);
        doc = documentRepository.save(doc);

        final UUID wsId = doc.getWorkspaceId();
        final UUID userId = principal.userId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                ingestionService.ingestAsync(documentId, wsId, userId);
            }
        });
        return DocumentResponse.from(
                doc,
                resolveWorkspaceName(doc.getWorkspaceId()),
                resolveUserName(doc.getUploadedBy()),
                false
        );
    }

    @Transactional
    public void deleteDocument(UserPrincipal principal, UUID documentId) {
        Document doc = findAccessibleDocument(principal, documentId);
        if (!principal.isAdmin() && !doc.getUploadedBy().equals(principal.userId())) {
            throw DomainExceptions.forbidden("Only administrators or the uploader can delete this document");
        }
        vectorStore.deleteByDocument(doc.getWorkspaceId(), documentId);
        chunkRepository.deleteByWorkspaceIdAndDocumentId(doc.getWorkspaceId(), documentId);
        String storagePath = doc.getStoragePath();
        documentRepository.delete(doc);
        storageService.deleteQuietly(storagePath);
    }

    private Document findAccessibleDocument(UserPrincipal principal, UUID documentId) {
        if (principal.isGlobalAdmin()) {
            return documentRepository.findById(documentId)
                    .orElseThrow(() -> DomainExceptions.notFound("Document not found"));
        }
        return documentRepository.findByIdAndWorkspaceId(documentId, principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Document not found"));
    }

    private String resolveWorkspaceName(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .map(Workspace::getName)
                .orElse("");
    }

    private String resolveUserName(UUID userId) {
        return userRepository.findById(userId)
                .map(User::getFullName)
                .orElse("Workspace User");
    }

    private String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
