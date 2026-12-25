package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.repository.DocumentRepository;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final DocumentRepository documentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessControlService accessControl;

    public WorkspaceService(WorkspaceRepository workspaceRepository,
                            UserRepository userRepository,
                            DocumentRepository documentRepository,
                            PasswordEncoder passwordEncoder,
                            AccessControlService accessControl) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.passwordEncoder = passwordEncoder;
        this.accessControl = accessControl;
    }

    @Transactional(readOnly = true)
    public WorkspaceDetail getWorkspace(UserPrincipal principal) {
        Workspace ws = workspaceRepository.findById(principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));
        long memberCount = userRepository.countByWorkspaceId(ws.getId());
        long documentCount = documentRepository.countByWorkspaceId(ws.getId());
        return new WorkspaceDetail(
                ws.getId(), ws.getName(), ws.getSlug(), ws.getPlan(),
                memberCount, documentCount, ws.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<UserProfile> listUsers(UserPrincipal principal) {
        return userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId())
                .stream()
                .map(UserProfile::from)
                .toList();
    }

    @Transactional
    public UserProfile createUser(UserPrincipal principal, CreateUserRequest request) {
        accessControl.requireAdmin(principal);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "User email already exists: " + email);
        }

        User user = new User();
        user.setWorkspaceId(principal.workspaceId());
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role() != null ? request.role() : UserRole.MEMBER);
        user.setDepartment(request.department() != null ? request.department() : Department.GENERAL);
        user.setActive(true);
        user = userRepository.save(user);
        return UserProfile.from(user);
    }

    @Transactional
    public UserProfile updateUser(UserPrincipal principal, UUID targetUserId, UpdateUserRequest request) {
        accessControl.requireAdmin(principal);
        User user = userRepository.findByIdAndWorkspaceId(targetUserId, principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("User not found in workspace"));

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
        return UserProfile.from(user);
    }
}
