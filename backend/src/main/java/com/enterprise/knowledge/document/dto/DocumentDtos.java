package com.enterprise.knowledge.document.dto;

import com.enterprise.knowledge.domain.entity.Document;
import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.time.Instant;
import java.util.UUID;

public final class DocumentDtos {
    private DocumentDtos() {}

    public record DocumentResponse(
            UUID id,
            UUID workspaceId,
            String workspaceName,
            String title,
            String fileName,
            String fileType,
            long fileSizeBytes,
            String contentHash,
            String category,
            DocumentAccessLevel accessLevel,
            DocumentStatus status,
            int chunkCount,
            String errorMessage,
            UUID uploadedBy,
            String uploadedByName,
            boolean deduplicated,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static DocumentResponse from(Document doc, String uploadedByName, boolean deduplicated) {
            return from(doc, null, uploadedByName, deduplicated);
        }

        public static DocumentResponse from(Document doc, String workspaceName, String uploadedByName, boolean deduplicated) {
            return new DocumentResponse(
                    doc.getId(),
                    doc.getWorkspaceId(),
                    workspaceName,
                    doc.getTitle(),
                    doc.getFileName(),
                    doc.getFileExtension().toUpperCase(),
                    doc.getFileSize(),
                    doc.getContentHash(),
                    doc.getCategory(),
                    doc.getAccessLevel(),
                    doc.getStatus(),
                    doc.getChunkCount(),
                    doc.getErrorMessage(),
                    doc.getUploadedBy(),
                    uploadedByName,
                    deduplicated,
                    doc.getCreatedAt(),
                    doc.getUpdatedAt()
            );
        }
    }

    public record DocumentChunkResponse(
            UUID id,
            UUID documentId,
            String documentTitle,
            String fileName,
            int chunkIndex,
            int pageNumber,
            String sectionTitle,
            int paragraphIndex,
            String content,
            int tokenEstimate,
            DocumentAccessLevel accessLevel,
            String category
    ) {
        public static DocumentChunkResponse from(DocumentChunk c, String documentTitle, String fileName) {
            return new DocumentChunkResponse(
                    c.getId(),
                    c.getDocumentId(),
                    documentTitle,
                    fileName,
                    c.getChunkIndex(),
                    c.getPageNumber(),
                    c.getSectionTitle(),
                    c.getParagraphIndex(),
                    c.getContent(),
                    c.getTokenCount(),
                    c.getAccessLevel(),
                    c.getCategory()
            );
        }

        public static DocumentChunkResponse fromProjection(ChunkLexicalProjection p) {
            return new DocumentChunkResponse(
                    p.id(),
                    p.documentId(),
                    p.documentTitle(),
                    p.fileName(),
                    p.chunkIndex(),
                    p.pageNumber(),
                    p.sectionTitle(),
                    p.paragraphIndex(),
                    p.content(),
                    p.tokenCount(),
                    p.accessLevel(),
                    p.category()
            );
        }
    }
}
