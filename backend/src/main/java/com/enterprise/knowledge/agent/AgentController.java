package com.enterprise.knowledge.agent;

import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.agent.tool.ToolRegistry;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    private final AgentExecutionService executionService;
    private final ToolRegistry toolRegistry;
    private final IdempotencyService idempotencyService;
    private final AccessControlService accessControl;

    public AgentController(AgentExecutionService executionService,
                           ToolRegistry toolRegistry,
                           IdempotencyService idempotencyService,
                           AccessControlService accessControl) {
        this.executionService = executionService;
        this.toolRegistry = toolRegistry;
        this.idempotencyService = idempotencyService;
        this.accessControl = accessControl;
    }

    @GetMapping("/runs")
    public ResponseEntity<List<AgentRunSummary>> listRuns(@RequestParam(defaultValue = "30") int limit) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(executionService.listRuns(principal, limit));
    }

    @GetMapping("/runs/{runId}")
    public ResponseEntity<AgentRunDetail> getRun(@PathVariable UUID runId) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(executionService.getRunDetail(principal, runId));
    }

    @PostMapping("/runs/{runId}/interrupt")
    public ResponseEntity<AgentRunDetail> interrupt(@PathVariable UUID runId) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(executionService.interruptRun(principal, runId));
    }

    @PostMapping("/runs/{runId}/resume")
    public ResponseEntity<ChatAskResponse> resume(
            @PathVariable UUID runId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        String endpoint = "POST:/api/v1/agent/runs/" + runId + "/resume";
        String fingerprint = runId.toString();
        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), idempotencyKey, endpoint, fingerprint, ChatAskResponse.class);
        if (replay.isPresent()) {
            return ResponseEntity.status(replay.get().statusCode()).body(replay.get().body());
        }
        ChatAskResponse response = executionService.resumeRun(principal, runId);
        idempotencyService.saveRecord(principal.workspaceId(), principal.userId(), idempotencyKey, endpoint, fingerprint, 200, response);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/tools")
    public ResponseEntity<List<ToolDefinitionDto>> listTools() {
        accessControl.requireCurrentUser();
        return ResponseEntity.ok(toolRegistry.listDefinitions());
    }

    @GetMapping("/approvals")
    public ResponseEntity<List<ApprovalRequestDto>> listApprovals(
            @RequestParam(value = "status", required = false) ApprovalStatus status
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(executionService.listApprovals(principal, status));
    }

    @PostMapping("/approvals/{id}/decision")
    public ResponseEntity<ApprovalDecisionResponse> decideApproval(
            @PathVariable UUID id,
            @Valid @RequestBody ApprovalDecisionRequest request
    ) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(executionService.decideApproval(principal, id, request));
    }
}
