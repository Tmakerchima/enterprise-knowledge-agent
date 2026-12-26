package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.WorkspaceTenantSummary;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/workspaces")
public class WorkspacesController {

    private final WorkspaceService workspaceService;
    private final AccessControlService accessControl;

    public WorkspacesController(WorkspaceService workspaceService, AccessControlService accessControl) {
        this.workspaceService = workspaceService;
        this.accessControl = accessControl;
    }

    @GetMapping
    public ResponseEntity<List<WorkspaceTenantSummary>> listWorkspaces() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(workspaceService.listWorkspaces(principal));
    }
}
