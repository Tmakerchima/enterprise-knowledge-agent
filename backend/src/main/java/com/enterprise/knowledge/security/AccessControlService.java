package com.enterprise.knowledge.security;

import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
public class AccessControlService {

    public UserPrincipal requireCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw DomainExceptions.unauthorized("Authentication required");
        }
        return principal;
    }

    public void requireAdmin(UserPrincipal principal) {
        if (!principal.isAdmin()) {
            throw DomainExceptions.forbidden("Administrator privileges are required for this action");
        }
    }

    public void requireGlobalAdmin(UserPrincipal principal) {
        if (!principal.isGlobalAdmin()) {
            throw DomainExceptions.forbidden("Global administrator privileges are required for this action");
        }
    }

    /**
     * Resolves the effective workspace scope for read/search operations.
     * - GLOBAL_ADMIN: returns requestedWorkspaceId (or null to query across ALL workspaces).
     * - Tenant ADMIN / MEMBER: throws 403 FORBIDDEN if requestedWorkspaceId belongs to another tenant;
     *   otherwise strictly returns principal.workspaceId().
     */
    public UUID resolveTargetWorkspaceScope(UserPrincipal principal, UUID requestedWorkspaceId) {
        if (principal.isGlobalAdmin()) {
            return requestedWorkspaceId;
        }
        if (requestedWorkspaceId != null && !requestedWorkspaceId.equals(principal.workspaceId())) {
            throw DomainExceptions.forbidden("Cross-tenant workspace access requires GLOBAL_ADMIN privileges");
        }
        return principal.workspaceId();
    }

    /**
     * Resolves the concrete target workspace for write operations (e.g., document upload).
     * Non-GLOBAL_ADMIN users cannot target any workspace other than their own.
     */
    public UUID resolveWriteWorkspaceId(UserPrincipal principal, UUID targetWorkspaceId) {
        if (targetWorkspaceId == null || targetWorkspaceId.equals(principal.workspaceId())) {
            return principal.workspaceId();
        }
        if (!principal.isGlobalAdmin()) {
            throw DomainExceptions.forbidden("Uploading or writing to another tenant workspace requires GLOBAL_ADMIN privileges");
        }
        return targetWorkspaceId;
    }

    public Set<DocumentAccessLevel> resolveAllowedAccessLevels(UserPrincipal principal, DocumentAccessLevel requestedFilter) {
        Set<DocumentAccessLevel> allowed = principal.allowedAccessLevels();
        if (requestedFilter == null) {
            return allowed;
        }
        if (!allowed.contains(requestedFilter)) {
            throw DomainExceptions.forbidden("Access denied to document access level: " + requestedFilter);
        }
        return Set.of(requestedFilter);
    }

    public void requireDocumentAccess(UserPrincipal principal, DocumentAccessLevel accessLevel) {
        if (!principal.canAccess(accessLevel)) {
            throw DomainExceptions.forbidden("Insufficient RBAC permission for access level: " + accessLevel);
        }
    }
}
