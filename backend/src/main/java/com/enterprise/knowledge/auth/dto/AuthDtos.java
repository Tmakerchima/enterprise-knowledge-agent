package com.enterprise.knowledge.auth.dto;

import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank(message = "Workspace name is required")
            @Size(min = 2, max = 180, message = "Workspace name must be between 2 and 180 characters")
            String workspaceName,

            @NotBlank(message = "Full name is required")
            @Size(min = 1, max = 120, message = "Full name must be between 1 and 120 characters")
            String fullName,

            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {}

    public record UserProfile(
            UUID id,
            UUID workspaceId,
            String workspaceName,
            String email,
            String fullName,
            UserRole role,
            Department department,
            boolean active,
            Instant createdAt
    ) {
        public static UserProfile from(User u) {
            return from(u, null);
        }

        public static UserProfile from(User u, String workspaceName) {
            return new UserProfile(
                    u.getId(), u.getWorkspaceId(), workspaceName, u.getEmail(), u.getFullName(),
                    u.getRole(), u.getDepartment(), u.isActive(), u.getCreatedAt()
            );
        }
    }

    public record WorkspaceTenantSummary(
            UUID id,
            String name,
            String slug,
            String plan,
            long documentCount,
            long chunkCount,
            long userCount,
            Instant createdAt
    ) {}

    public record WorkspaceSummary(
            UUID id,
            String name,
            String slug,
            String plan,
            Instant createdAt
    ) {
        public static WorkspaceSummary from(Workspace w) {
            return new WorkspaceSummary(w.getId(), w.getName(), w.getSlug(), w.getPlan(), w.getCreatedAt());
        }
    }

    public record WorkspaceDetail(
            UUID id,
            String name,
            String slug,
            String plan,
            long memberCount,
            long documentCount,
            Instant createdAt
    ) {}

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            UserProfile user,
            WorkspaceSummary workspace
    ) {}

    public record MeResponse(
            UserProfile user,
            WorkspaceSummary workspace
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DemoAccountHint(
            String email,
            String displayName,
            UserRole role,
            Department department,
            String demoPassword
    ) {}

    public record DemoStatusResponse(
            boolean enabled,
            String workspaceName,
            List<DemoAccountHint> accounts
    ) {}

    public record CreateUserRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotBlank(message = "Full name is required")
            @Size(min = 1, max = 120)
            String fullName,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password,

            UserRole role,
            Department department
    ) {}

    public record UpdateUserRequest(
            @Size(min = 1, max = 120)
            String fullName,
            UserRole role,
            Department department,
            Boolean active
    ) {}
}
