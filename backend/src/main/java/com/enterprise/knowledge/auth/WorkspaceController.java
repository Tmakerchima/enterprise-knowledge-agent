package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace")
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final AccessControlService accessControl;

    public WorkspaceController(WorkspaceService workspaceService, AccessControlService accessControl) {
        this.workspaceService = workspaceService;
        this.accessControl = accessControl;
    }

    @GetMapping
    public ResponseEntity<WorkspaceDetail> getWorkspace() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(workspaceService.getWorkspace(principal));
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserProfile>> listUsers() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(workspaceService.listUsers(principal));
    }

    @PostMapping("/users")
    public ResponseEntity<UserProfile> createUser(@Valid @RequestBody CreateUserRequest request) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceService.createUser(principal, request));
    }

    @PatchMapping("/users/{id}")
    public ResponseEntity<UserProfile> updateUser(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(workspaceService.updateUser(principal, id, request));
    }
}
