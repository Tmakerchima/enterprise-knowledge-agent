// 声明这个文件属于用户认证与工作空间模块
package com.enterprise.knowledge.auth;

// 引入数据盒子、异常、数据库实体、仓库、加密工具和权限检查器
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

// 公司空间和员工花名册的业务大管家：管查公司、查员工、招新人和调岗位
@Service
public class WorkspaceService {

    // 公司房间数据库仓库
    private final WorkspaceRepository workspaceRepository;
    // 员工账号数据库仓库
    private final UserRepository userRepository;
    // 文档资料数据库仓库（用来数文档数量）
    private final DocumentRepository documentRepository;
    // 文档切片数据库仓库（用来数知识块数量）
    private final DocumentChunkRepository chunkRepository;
    // 密码加密器，给新员工密码加密用
    private final PasswordEncoder passwordEncoder;
    // 权限保安，专门拦截非管理员的越权操作
    private final AccessControlService accessControl;

    // 构造方法：把各个仓库、密码加密器和权限保安都装配好
    public WorkspaceService(WorkspaceRepository workspaceRepository,
                            UserRepository userRepository,
                            DocumentRepository documentRepository,
                            DocumentChunkRepository chunkRepository,
                            PasswordEncoder passwordEncoder,
                            AccessControlService accessControl) {
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
        // 保存用户仓库
        this.userRepository = userRepository;
        // 保存文档仓库
        this.documentRepository = documentRepository;
        // 保存切片仓库
        this.chunkRepository = chunkRepository;
        // 保存密码加密器
        this.passwordEncoder = passwordEncoder;
        // 保存权限检查器
        this.accessControl = accessControl;
    }

    // 查看当前工作空间的详情（含员工数和文档总数）
    @Transactional(readOnly = true)
    public WorkspaceDetail getWorkspace(UserPrincipal principal) {
        // 先找出用户自己所属的那家公司
        Workspace ws = workspaceRepository.findById(principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));
        // 统计人数：超管看全平台总人数，普通人只看本公司人数
        long memberCount = principal.isGlobalAdmin()
                ? userRepository.count()
                : userRepository.countByWorkspaceId(ws.getId());
        // 统计文档数：超管看全平台总文档数，普通人只看本公司文档数
        long documentCount = principal.isGlobalAdmin()
                ? documentRepository.count()
                : documentRepository.countByWorkspaceId(ws.getId());
        // 打包公司基础信息和统计数字返回
        return new WorkspaceDetail(
                ws.getId(), ws.getName(), ws.getSlug(), ws.getPlan(),
                memberCount, documentCount, ws.getCreatedAt()
        );
    }

    // 列出当前用户能访问的公司列表，并按文档数量从多到少排好队
    @Transactional(readOnly = true)
    public List<WorkspaceTenantSummary> listWorkspaces(UserPrincipal principal) {
        // 超管能看到平台里所有公司，其他人只能看到自己所在的一家公司
        List<Workspace> workspaces = principal.isGlobalAdmin()
                ? workspaceRepository.findAll()
                : workspaceRepository.findById(principal.workspaceId()).map(List::of).orElse(List.of());

        // 挨家统计文档数、知识切片数和员工数，然后排好序返回
        return workspaces.stream()
                // 把每家公司对象转换成带统计数字的摘要卡片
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
                // 文档越多的公司排越前面，文档一样多就按名字字母排序
                .sorted(Comparator.comparingLong(WorkspaceTenantSummary::documentCount).reversed()
                        .thenComparing(WorkspaceTenantSummary::name))
                // 收集成列表返回
                .toList();
    }

    // 列出花名册里的员工列表（超管看全平台员工，普通人只看本公司同事）
    @Transactional(readOnly = true)
    public List<UserProfile> listUsers(UserPrincipal principal) {
        // 先把所有公司编号和公司名字做成一个速查字典，方便后面贴公司名
        Map<UUID, String> workspaceNames = workspaceRepository.findAll().stream()
                .collect(Collectors.toMap(Workspace::getId, Workspace::getName, (a, b) -> a));

        // 按入职先后顺序查出有权限查看的员工列表
        List<User> users = principal.isGlobalAdmin()
                ? userRepository.findAllByOrderByCreatedAtAsc()
                : userRepository.findByWorkspaceIdOrderByCreatedAtAsc(principal.workspaceId());

        // 给每位员工贴上公司名称，转成对外展示的档案卡片
        return users.stream()
                .map(u -> UserProfile.from(u, workspaceNames.getOrDefault(u.getWorkspaceId(), "")))
                .toList();
    }

    // 管理员创建一个新员工账号
    @Transactional
    public UserProfile createUser(UserPrincipal principal, CreateUserRequest request) {
        // 第一关：必须先确认操作者本人是管理员
        accessControl.requireAdmin(principal);

        // 决定新员工角色，如果没传就默认是普通成员
        UserRole targetRole = request.role() != null ? request.role() : UserRole.MEMBER;
        // Strict privilege escalation guard: only GLOBAL_ADMIN can assign GLOBAL_ADMIN!
        // 严防越权提拔：普通公司管理员绝不能凭空造一个“超级管理员”出来
        if (targetRole == UserRole.GLOBAL_ADMIN && !principal.isGlobalAdmin()) {
            // 发现越权企图，立刻抛出 403 拒绝
            throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can assign the GLOBAL_ADMIN role");
        }

        // 把邮箱去空格转小写，准备查重
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        // 检查这个邮箱是不是已经被别人注册用了
        if (userRepository.existsByEmailIgnoreCase(email)) {
            // 邮箱撞车了，抛出 409 冲突错误
            throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "User email already exists: " + email);
        }

        // 组装全新员工的数据实体
        User user = new User();
        // 把新员工放进管理员所在的公司空间
        user.setWorkspaceId(principal.workspaceId());
        // 设置整理好的邮箱
        user.setEmail(email);
        // 设置员工姓名
        user.setFullName(request.fullName().trim());
        // 把明文密码放进加密绞肉机再保存
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        // 设置角色等级
        user.setRole(targetRole);
        // 设置所属部门，没选就默认综合部
        user.setDepartment(request.department() != null ? request.department() : Department.GENERAL);
        // 新账号默认是启用状态
        user.setActive(true);
        // 正式写入数据库
        user = userRepository.save(user);

        // 查出公司名字，组装成完整档案返回给前端
        String wsName = workspaceRepository.findById(user.getWorkspaceId()).map(Workspace::getName).orElse(null);
        // 返回建好的员工档案卡片
        return UserProfile.from(user, wsName);
    }

    // 管理员修改某位员工的姓名、职位、部门或停用/启用状态
    @Transactional
    public UserProfile updateUser(UserPrincipal principal, UUID targetUserId, UpdateUserRequest request) {
        // 第一关：确认操作者是管理员
        accessControl.requireAdmin(principal);

        // 查出要被修改的那位员工（普通管理员只能改自己公司里的人）
        User user = principal.isGlobalAdmin()
                ? userRepository.findById(targetUserId)
                        .orElseThrow(() -> DomainExceptions.notFound("User not found"))
                : userRepository.findByIdAndWorkspaceId(targetUserId, principal.workspaceId())
                        .orElseThrow(() -> DomainExceptions.notFound("User not found in workspace"));

        // Strict privilege escalation guard: non-GLOBAL_ADMIN cannot modify GLOBAL_ADMIN or promote to GLOBAL_ADMIN!
        // 第二道防线：非超级管理员不准动超管账号，也不准把别人提拔成超管
        if (!principal.isGlobalAdmin()) {
            // 如果目标本来就是超管，普通管理员无权碰他
            if (user.getRole() == UserRole.GLOBAL_ADMIN) {
                // 拒绝修改超管账号
                throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can modify a GLOBAL_ADMIN user");
            }
            // 如果想把对方升成超管，普通管理员也没这个权力
            if (request.role() == UserRole.GLOBAL_ADMIN) {
                // 拒绝越权授衔
                throw DomainExceptions.forbidden("Only GLOBAL_ADMIN can assign the GLOBAL_ADMIN role");
            }
        }

        // 如果传了新名字且不是空白，就更新姓名
        if (request.fullName() != null && !request.fullName().isBlank()) {
            // 保存去空格后的新姓名
            user.setFullName(request.fullName().trim());
        }
        // 如果传了新角色，就调动角色
        if (request.role() != null) {
            // 更新用户角色
            user.setRole(request.role());
        }
        // 如果传了新部门，就调动部门
        if (request.department() != null) {
            // 更新用户部门
            user.setDepartment(request.department());
        }
        // 如果传了启用/停用开关，就更新账号状态
        if (request.active() != null) {
            // 防止管理员一不小心把自己账号给封了导致再也登不进去
            if (targetUserId.equals(principal.userId()) && !request.active()) {
                // 拦截“自封账号”的危险操作
                throw DomainExceptions.badRequest("VALIDATION_ERROR", "Administrators cannot disable their own account");
            }
            // 更新账号的启用状态
            user.setActive(request.active());
        }
        // 把修改后的员工信息存回数据库
        user = userRepository.save(user);
        // 查出所属公司名称
        String wsName = workspaceRepository.findById(user.getWorkspaceId()).map(Workspace::getName).orElse(null);
        // 返回更新后的员工资料卡片
        return UserProfile.from(user, wsName);
    }
}
