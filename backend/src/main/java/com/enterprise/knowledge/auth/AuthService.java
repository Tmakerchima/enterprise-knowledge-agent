// 声明这个文件属于用户注册、登录和认证模块
package com.enterprise.knowledge.auth;

// 引入认证数据盒子、异常、配置、数据库实体、仓库、加密工具和文字处理类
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

// 认证业务大管家：亲手处理开公司注册、核对密码登录和生成演示账号提示
@Service
public class AuthService {

    // 用来存取公司（工作空间）数据的数据库仓库
    private final WorkspaceRepository workspaceRepository;
    // 用来存取员工账号数据的数据库仓库
    private final UserRepository userRepository;
    // 密码加密绞肉机，负责把明文密码变成不可逆乱码
    private final PasswordEncoder passwordEncoder;
    // 电子通行证制造机，登录成功就发一张 JWT
    private final JwtService jwtService;
    // 系统配置面板，用来读取演示模式设置
    private final AppProperties appProperties;

    // 构造方法：把所需仓库、加密器、发证机和配置都准备好
    public AuthService(WorkspaceRepository workspaceRepository,
                       UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AppProperties appProperties) {
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
        // 保存用户仓库
        this.userRepository = userRepository;
        // 保存密码加密器
        this.passwordEncoder = passwordEncoder;
        // 保存 JWT 服务
        this.jwtService = jwtService;
        // 保存系统配置
        this.appProperties = appProperties;
    }

    // 办理新公司和新老板注册，包在一个事务里保证要么全成功、要么全回滚
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        // 把邮箱去空格并统一变成小写，避免大小写不同算成两个账号
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        // 查查数据库里这个邮箱是不是已经被别人注册过了
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            // 如果已被占用，抛出 409 冲突错误提醒换个邮箱
            throw DomainExceptions.conflict("DUPLICATE_RESOURCE", "Email is already registered: " + normalizedEmail);
        }

        // 先给新来的老板建一间专属公司房间（工作空间）
        Workspace workspace = new Workspace();
        // 填上公司名称（顺手去掉前后空格）
        workspace.setName(request.workspaceName().trim());
        // 根据公司名字造一个全站唯一的英文网址代号（slug）
        workspace.setSlug(generateUniqueSlug(request.workspaceName()));
        // 默认开通企业版套餐
        workspace.setPlan("ENTERPRISE");
        // 把新公司正式存进数据库，拿到自动生成的编号
        workspace = workspaceRepository.save(workspace);

        // 再创建第一位创始人账号
        User user = new User();
        // 把创始人绑定到刚才新建的公司房间里
        user.setWorkspaceId(workspace.getId());
        // 填上整理好的小写邮箱
        user.setEmail(normalizedEmail);
        // 把密码放进加密绞肉机里单向加密，存进数据库别人也看不懂
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        // 填上用户真实姓名
        user.setFullName(request.fullName().trim());
        // 公司第一位注册的人自动当管理员
        user.setRole(UserRole.ADMIN);
        // 默认归到综合部门
        user.setDepartment(Department.GENERAL);
        // 账号默认处于正常可用状态
        user.setActive(true);
        // 把新用户存进数据库
        user = userRepository.save(user);

        // 立刻给他印一张通行证，打包好登录结果返回
        return buildAuthResponse(user, workspace);
    }

    // 办理账号密码登录（只读事务，只查数据不改库）
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        // 把输入的邮箱去空格并转小写
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        // 按邮箱去数据库找人，找不到就统一说“邮箱或密码错”保护隐私
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> DomainExceptions.badRequest("INVALID_CREDENTIALS", "Invalid email or password"));

        // 检查这个账号有没有被管理员停用拉黑
        if (!user.isActive()) {
            // 账号被禁用时拒绝登录并提示联系管理员
            throw DomainExceptions.forbidden("Account is disabled. Contact your workspace administrator.");
        }
        // 把用户输入的明文密码和数据库里的加密乱码做比对，看是不是同一把钥匙
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            // 密码不对就报错拒绝放行
            throw DomainExceptions.badRequest("INVALID_CREDENTIALS", "Invalid email or password");
        }

        // 找出这位员工所属的公司信息
        Workspace workspace = workspaceRepository.findById(user.getWorkspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));

        // 全部验证通过，签发新通行证并返回个人与公司信息
        return buildAuthResponse(user, workspace);
    }

    // 查询当前登录用户自己的最新档案和所属公司概况
    @Transactional(readOnly = true)
    public MeResponse me(UserPrincipal principal) {
        // 根据身份卡里的编号从数据库重新查一次最新用户记录
        User user = userRepository.findByIdAndWorkspaceId(principal.userId(), principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("User not found"));
        // 查出所属公司的最新信息
        Workspace workspace = workspaceRepository.findById(principal.workspaceId())
                .orElseThrow(() -> DomainExceptions.notFound("Workspace not found"));
        // 把用户档案和公司简介装进一个盒子返回
        return new MeResponse(UserProfile.from(user, workspace.getName()), WorkspaceSummary.from(workspace));
    }

    // 检查是否开启了“演示样板间”，并返回可供体验的 4 个演示账号
    public DemoStatusResponse demoStatus() {
        // 从系统总控面板取出演示模式设置
        AppProperties.Demo demo = appProperties.getDemo();
        // 只有开启了演示播种并且配好了管理员密码，才算真正启用
        boolean enabled = demo.isSeedEnabled()
                && demo.getAdminPassword() != null && !demo.getAdminPassword().isBlank();
        // 如果没开启演示模式，就告诉前端不要展示体验账号
        if (!enabled) {
            // 返回未启用状态和空账号列表
            return new DemoStatusResponse(false, null, List.of());
        }
        // 看看是否允许把演示密码直接送给前端“一键填入”
        boolean autofill = demo.isAutofillEnabled();
        // 取出管理员演示密码作为兜底默认密码
        String adminPwd = demo.getAdminPassword();
        // 取出超管演示密码，没单独设就借用管理员密码
        String globalPwd = (demo.getGlobalAdminPassword() != null && !demo.getGlobalAdminPassword().isBlank())
                ? demo.getGlobalAdminPassword() : adminPwd;
        // 取出财务演示密码，没单独设就借用管理员密码
        String financePwd = (demo.getFinancePassword() != null && !demo.getFinancePassword().isBlank())
                ? demo.getFinancePassword() : adminPwd;
        // 取出普通员工演示密码，没单独设就借用管理员密码
        String memberPwd = (demo.getMemberPassword() != null && !demo.getMemberPassword().isBlank())
                ? demo.getMemberPassword() : adminPwd;

        // 拼装 4 个不同权限等级的体验账号卡片，方便访客对比权限隔离效果
        List<DemoAccountHint> accounts = List.of(
                // 1 号体验账号：能看全平台所有公司的超级管理员
                new DemoAccountHint(demo.getGlobalAdminEmail(), "全球管理员（全平台 12 家企业 · 全部文档）",
                        UserRole.GLOBAL_ADMIN, Department.GENERAL, autofill ? globalPwd : null),
                // 2 号体验账号：只能看星辰智联本公司全部文档的管理员
                new DemoAccountHint(demo.getAdminEmail(), "星辰智联管理员（仅本公司 5 份文档）",
                        UserRole.ADMIN, Department.GENERAL, autofill ? adminPwd : null),
                // 3 号体验账号：能看本公司公开和财务文档的财务专员
                new DemoAccountHint(demo.getFinanceEmail(), "星辰智联财务专员（本公司全员+财务）",
                        UserRole.MEMBER, Department.FINANCE, autofill ? financePwd : null),
                // 4 号体验账号：只能看本公司公开文档的普通研发员工
                new DemoAccountHint(demo.getMemberEmail(), "星辰智联普通员工（仅本公司全员）",
                        UserRole.MEMBER, Department.ENGINEERING, autofill ? memberPwd : null)
        );
        // 返回启用状态、演示公司名字和 4 张体验账号卡
        return new DemoStatusResponse(true, demo.getWorkspaceName(), accounts);
    }

    // 统一打包登录/注册成功的回执（包含通行证、有效期、用户和公司信息）
    private AuthResponse buildAuthResponse(User user, Workspace workspace) {
        // 调用发证机为这位用户签发一张 JWT 电子通行证
        String token = jwtService.generateToken(user);
        // 组装完整的认证响应对象返回给前端
        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                UserProfile.from(user, workspace.getName()),
                WorkspaceSummary.from(workspace)
        );
    }

    // 把公司名字整理成干净且全站不重名的短英文代号（slug）
    private String generateUniqueSlug(String name) {
        // 把文字做标准化拆解，非字母数字换成横杠，去掉首尾横杠并转小写
        String ascii = Normalizer.normalize(name == null ? "workspace" : name, Normalizer.Form.NFKD)
                .replaceAll("[^\\p{Alnum}]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase(Locale.ROOT);
        // 如果公司名全是中文导致过滤完变空了，就先给个默认前缀“ws”
        if (ascii.isBlank()) {
            // 兜底短名称
            ascii = "ws";
        }
        // 如果代号超过 40 个字符，就截短到 40 位防止太长
        if (ascii.length() > 40) {
            // 保留前 40 个字符
            ascii = ascii.substring(0, 40);
        }
        // 先拿这个整理好的代号作为候选名
        String candidate = ascii;
        // 如果数据库里已经有人叫这个代号了，就在屁股后面拼 6 位随机字符重试
        while (workspaceRepository.existsBySlug(candidate)) {
            // 加上一段 6 位随机短码避免撞名
            candidate = ascii + "-" + UUID.randomUUID().toString().substring(0, 6);
        }
        // 返回独一无二的最终公司代号
        return candidate;
    }
}
