package com.enterprise.knowledge.document;

import com.enterprise.knowledge.agent.IdempotencyService;
import com.enterprise.knowledge.document.dto.DocumentDtos.*;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.DocumentStatus;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final DocumentService documentService;
    private final AccessControlService accessControl;
    private final IdempotencyService idempotencyService;

    public DocumentController(DocumentService documentService,
                              AccessControlService accessControl,
                              IdempotencyService idempotencyService) {
        this.documentService = documentService;
        this.accessControl = accessControl;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "accessLevel", required = false, defaultValue = "ALL_EMPLOYEES") DocumentAccessLevel accessLevel,
            @RequestParam(value = "category", required = false, defaultValue = "GENERAL") String category,
            @RequestParam(value = "targetWorkspaceId", required = false) UUID targetWorkspaceId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        String fingerprint = (file.getOriginalFilename() == null ? "" : file.getOriginalFilename())
                + "|" + file.getSize() + "|" + (title == null ? "" : title)
                + "|" + accessLevel + "|" + category
                + "|" + (targetWorkspaceId == null ? "" : targetWorkspaceId);

        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), idempotencyKey,
                "POST:/api/v1/documents/upload", fingerprint, DocumentResponse.class);
        if (replay.isPresent()) {
            return ResponseEntity.status(replay.get().statusCode()).body(replay.get().body());
        }

        DocumentResponse response = documentService.upload(principal, file, title, accessLevel, category, targetWorkspaceId, false);
        int statusCode = response.deduplicated() ? HttpStatus.OK.value() : HttpStatus.ACCEPTED.value();
        idempotencyService.saveRecord(
                principal.workspaceId(), principal.userId(), idempotencyKey,
                "POST:/api/v1/documents/upload", fingerprint, statusCode, response);
        return ResponseEntity.status(statusCode).body(response);
    }

    @GetMapping
    public ResponseEntity<List<DocumentResponse>> list(
            @RequestParam(value = "status", required = false) DocumentStatus status,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "accessLevel", required = false) DocumentAccessLevel accessLevel,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "workspaceId", required = false) UUID workspaceId
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(documentService.listDocuments(principal, status, category, accessLevel, q, workspaceId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DocumentResponse> get(@PathVariable UUID id) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(documentService.getDocument(principal, id));
    }

    @GetMapping("/{id}/chunks")
    public ResponseEntity<List<DocumentChunkResponse>> getChunks(
            @PathVariable UUID id,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(documentService.getDocumentChunks(principal, id, limit, offset));
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<DocumentResponse> retry(@PathVariable UUID id) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(documentService.retryIngestion(principal, id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        documentService.deleteDocument(principal, id);
        return ResponseEntity.noContent().build();
    }
}
