package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.domain.entity.Workspace;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.repository.UserRepository;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.JwtService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties appProperties;

    public AuthService(WorkspaceRepository workspaceRepository,
                       UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AppProperties appProperties) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.appProperties = appProperties;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "Email is already registered: " + normalizedEmail);
        }

        Workspace workspace = new Workspace();
        workspace.setName(request.workspaceName().trim());
        workspace.setSlug(generateUniqueSlug(request.workspaceName()));
        workspace.setPlan("ENTERPRISE");
        workspace = workspaceRepository.save(workspace);

        User user = new User();
        user.setWorkspaceId(workspace.getId());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setRole(UserRole.ADMIN);
        user.setDepartment(Department.GENERAL);
        user.setActive(true);
        user = userRepository.save(user);

        return buildAuthResponse(user, workspace);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> DomainExceptions.badRequest("INVALID_CREDENTIALS", "Invalid email or password"));

        if (!user.isActive()) {
            throw DomainExceptions.forbidden("Account is disabled. Contact your workspace administrator.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw DomainExceptions.badRequest("INVALID_CREDENTIALS", "Invalid email or password");
        }

        Workspace workspace = workspaceRepository.findById(user.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));

        return buildAuthResponse(user, workspace);
    }

    @Transactional(readOnly = true)
    public MeResponse me(UserPrincipal principal) {
        User user = userRepository.findByIdAndWorkspaceId(principal.userId(), principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("User not found"));
        Workspace workspace = workspaceRepository.findById(principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));
        return new MeResponse(UserProfile.from(user, workspace.getName()), WorkspaceSummary.from(workspace));
    }

    public DemoStatusResponse demoStatus() {
        AppProperties.Demo demo = appProperties.getDemo();
        boolean enabled = demo.isSeedEnabled()
                && demo.getAdminPassword() != null && !demo.getAdminPassword().isBlank();
        if (!enabled) {
            return new DemoStatusResponse(false, null, List.of());
        }
        boolean autofill = demo.isAutofillEnabled();
        String adminPwd = demo.getAdminPassword();
        String globalPwd = (demo.getGlobalAdminPassword() != null && !demo.getGlobalAdminPassword().isBlank())
                ? demo.getGlobalAdminPassword() : adminPwd;
        String financePwd = (demo.getFinancePassword() != null && !demo.getFinancePassword().isBlank())
                ? demo.getFinancePassword() : adminPwd;
        String memberPwd = (demo.getMemberPassword() != null && !demo.getMemberPassword().isBlank())
                ? demo.getMemberPassword() : adminPwd;

        List<DemoAccountHint> accounts = List.of(
                new DemoAccountHint(demo.getGlobalAdminEmail(), "全球管理员（全平台 12 家企业 · 全部文档）",
                        UserRole.GLOBAL_ADMIN, Department.GENERAL, autofill ? globalPwd : null),
                new DemoAccountHint(demo.getAdminEmail(), "星辰智联管理员（仅本公司 5 份文档）",
                        UserRole.ADMIN, Department.GENERAL, autofill ? adminPwd : null),
                new DemoAccountHint(demo.getFinanceEmail(), "星辰智联财务专员（本公司全员+财务）",
                        UserRole.MEMBER, Department.FINANCE, autofill ? financePwd : null),
                new DemoAccountHint(demo.getMemberEmail(), "星辰智联普通员工（仅本公司全员）",
                        UserRole.MEMBER, Department.ENGINEERING, autofill ? memberPwd : null)
        );
        return new DemoStatusResponse(true, demo.getWorkspaceName(), accounts);
    }

    private AuthResponse buildAuthResponse(User user, Workspace workspace) {
        String token = jwtService.generateToken(user);
        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                UserProfile.from(user, workspace.getName()),
                WorkspaceSummary.from(workspace)
        );
    }

    private String generateUniqueSlug(String name) {
        String ascii = Normalizer.normalize(name == null ? "workspace" : name, Normalizer.Form.NFKD)
                .replaceAll("[^\\p{Alnum}]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase(Locale.ROOT);
        if (ascii.isBlank()) {
            ascii = "ws";
        }
        if (ascii.length() > 40) {
            ascii = ascii.substring(0, 40);
        }
        String candidate = ascii;
        while (workspaceRepository.existsBySlug(candidate)) {
            candidate = ascii + "-" + UUID.randomUUID().toString().substring(0, 6);
        }
        return candidate;
    }
}
