package com.enterprise.knowledge.security;

import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.domain.enums.UserRole;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

public record UserPrincipal(
        UUID userId,
        UUID workspaceId,
        String email,
        String fullName,
        UserRole role,
        Department department
) {
    public boolean isGlobalAdmin() {
        return role == UserRole.GLOBAL_ADMIN;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN || role == UserRole.GLOBAL_ADMIN;
    }

    public Set<DocumentAccessLevel> allowedAccessLevels() {
        if (isAdmin()) {
            return EnumSet.allOf(DocumentAccessLevel.class);
        }
        if (department == Department.FINANCE) {
            return EnumSet.of(DocumentAccessLevel.ALL_EMPLOYEES, DocumentAccessLevel.FINANCE);
        }
        return EnumSet.of(DocumentAccessLevel.ALL_EMPLOYEES);
    }

    public boolean canAccess(DocumentAccessLevel level) {
        return allowedAccessLevels().contains(level);
    }
}
