package com.enterprise.knowledge.security;

import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;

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
