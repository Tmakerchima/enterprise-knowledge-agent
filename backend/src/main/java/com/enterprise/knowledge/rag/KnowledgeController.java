package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.rag.dto.RagDtos.KnowledgeSearchRequest;
import com.enterprise.knowledge.rag.dto.RagDtos.KnowledgeSearchResponse;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {

    private final HybridRetrievalService retrievalService;
    private final AccessControlService accessControl;

    public KnowledgeController(HybridRetrievalService retrievalService, AccessControlService accessControl) {
        this.retrievalService = retrievalService;
        this.accessControl = accessControl;
    }

    @PostMapping("/search")
    public ResponseEntity<KnowledgeSearchResponse> search(@Valid @RequestBody KnowledgeSearchRequest request) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(retrievalService.search(principal, request));
    }
}
