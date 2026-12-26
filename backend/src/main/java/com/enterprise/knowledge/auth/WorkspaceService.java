package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessControlService accessControl;

    public WorkspaceService(WorkspaceRepository workspaceRepository,
                            UserRepository userRepository,
                            DocumentRepository documentRepository,
                            DocumentChunkRepository chunkRepository,
                            PasswordEncoder passwordEncoder,
                            AccessControlService accessControl) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.passwordEncoder = passwordEncoder;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public WorkspaceDetail getWorkspace(UserPrincipal principal) {
        Workspace ws = workspaceRepository.findById(principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));
        long memberCount = principal.isGlobalAdmin()
                ? userRepository.count()
                : userRepository.countByWorkspaceId(ws.getId());
        long documentCount = principal.isGlobalAdmin()
                ? documentRepository.count()
                : documentRepository.countByWorkspaceId(ws.getId());
        return new WorkspaceDetail(
                ws.getId(), ws.getName(), ws.getSlug(), ws.getPlan(),
                memberCount, documentCount, ws.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<WorkspaceTenantSummary> listWorkspaces(UserPrincipal principal) {
        List<Workspace> workspaces = principal.isGlobalAdmin()
                ? workspaceRepository.findAll()
                : workspaceRepository.findById(principal.workspaceId()).map(List::of).orElse(List.of());

        return workspaces.stream()
                .map(w -> new WorkspaceTenantSummary(
                        w.getId(),
                        w.getName(),
                        w.getSlug(),
                        w.getPlan(),
                        documentRepository.countByWorkspaceId(w.getId()),
                        chunkRepository.countByWorkspaceId(w.getId()),
                        userRepository.countByWorkspaceId(w.getId()),
                        w.getCreatedAt()
                ))
                .sorted(Comparator.comparingLong(WorkspaceTenantSummary::documentCount).reversed()
                        .thenComparing(WorkspaceTenantSummary::name))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserProfile> listUsers(UserPrincipal principal) {
        Map<UUID, String> workspaceNames = workspaceRepository.findAll().stream()
                .collect(Collectors.toMap(Workspace::getId, Workspace::getName, (a, b) -> a));

        List<User> users = principal.isGlobalAdmin()
                ? userRepository.findAllByOrderByCreatedAtAsc()
                : userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId());

        return users.stream()
                .map(u -> UserProfile.from(u, workspaceNames.getOrDefault(u.getWorkspaceId(), "")))
                .toList();
    }

    @Transactional
    public UserProfile createUser(UserPrincipal principal, CreateUserRequest request) {
        accessControl.requireAdmin(principal);

        UserRole targetRole = request.role() != null ? request.role() : UserRole.MEMBER;
        // Strict privilege escalation guard: only GLOBAL_ADMIN can assign GLOBAL_ADMIN!
        if (targetRole == UserRole.GLOBAL_ADMIN && !principal.isGlobalAdmin()) {
            throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can assign the GLOBAL_ADMIN role");
        }

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "User email already exists: " + email);
        }

        User user = new User();
        user.setWorkspaceId(principal.workspaceId());
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(targetRole);
        user.setDepartment(request.department() != null ? request.department() : Department.GENERAL);
        user.setActive(true);
        user = userRepository.save(user);

        String wsName = workspaceRepository.findById(user.getWorkspaceId()).map(Workspace::getName).orElse(null);
        return UserProfile.from(user, wsName);
    }

    @Transactional
    public UserProfile updateUser(UserPrincipal principal, UUID targetUserId, UpdateUserRequest request) {
        accessControl.requireAdmin(principal);

        User user = principal.isGlobalAdmin()
                ? userRepository.findById(targetUserId)
                        .orElseThrow(() -> DomainExceptions.notFound("User not found"))
                : userRepository.findByIdAndWorkspaceId(targetUserId, principal.workspaceId())
                        .orElseThrow(() -> DomainExceptions.notFound("User not found in workspace"));

        // Strict privilege escalation guard: non-GLOBAL_ADMIN cannot modify GLOBAL_ADMIN or promote to GLOBAL_ADMIN!
        if (!principal.isGlobalAdmin()) {
            if (user.getRole() == UserRole.GLOBAL_ADMIN) {
                throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can modify a GLOBAL_ADMIN user");
            }
            if (request.role() == UserRole.GLOBAL_ADMIN) {
                throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can assign the GLOBAL_ADMIN role");
            }
        }

        if (request.fullName() != null && !request.fullName().isBlank()) {
            user.setFullName(request.fullName().trim());
        }
        if (request.role() != null) {
            user.setRole(request.role());
        }
        if (request.department() != null) {
            user.setDepartment(request.department());
        }
        if (request.active() != null) {
            if (targetUserId.equals(principal.userId()) && !request.active()) {
                throw DomainExceptions.badRequest("VALIDATION_ERROR", "Administrators cannot disable their own account");
            }
            user.setActive(request.active());
        }
        user = userRepository.save(user);
        String wsName = workspaceRepository.findById(user.getWorkspaceId()).map(Workspace::getName).orElse(null);
        return UserProfile.from(user, wsName);
    }
}
