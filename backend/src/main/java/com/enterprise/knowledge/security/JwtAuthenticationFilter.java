// 声明这个文件属于系统的安全权限模块
package com.enterprise.knowledge.security;

// 引入用户数据、数据库查询、网页请求过滤器和 Spring 安全组件
import com.enterprise.knowledge.domain.entity.User;
import com.enterprise.knowledge.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

// 大门口的安检员：每个网络请求进来前，先检查一次它的电子通行证（JWT）
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    // 用来验明通行证真假的验票机
    private final JwtService jwtService;
    // 用来去数据库核对用户最新状态的查人工具
    private final UserRepository userRepository;

    // 构造方法：把验票机和数据库查人工具交给安检员
    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        // 保存 JWT 验票服务
        this.jwtService = jwtService;
        // 保存用户数据库仓库
        this.userRepository = userRepository;
    }

    // 每次收到网页请求时都会自动执行这一关的安检流程
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 从请求信封的 Authorization 头里取出通行证文字
        String header = request.getHeader("Authorization");
        // 检查信封里是不是带着标准的“Bearer ”开头通行证
        if (header != null && header.startsWith("Bearer ")) {
            // 剪掉前面 7 个字符的“Bearer ”，再去掉首尾多余空格，拿到纯通行证
            String token = header.substring(7).trim();
            // 把通行证塞进验票机，看看是不是真的、有没有过期
            Optional<UserPrincipal> parsed = jwtService.parseToken(token);
            // 如果通行证有效，能读出里面的身份信息
            if (parsed.isPresent()) {
                // 取出通行证上写着的用户身份快照
                UserPrincipal tokenPrincipal = parsed.get();
                // Reload active user state from DB so role/department/active updates take effect immediately
                // 再去数据库查一下本人最新信息，确保刚改的职位或封号立刻生效
                Optional<User> dbUserOpt = userRepository.findByIdAndWorkspaceId(
                        tokenPrincipal.userId(), tokenPrincipal.workspaceId());
                // 确认数据库里真有这个人，而且账号还是正常启用状态
                if (dbUserOpt.isPresent() && dbUserOpt.get().isActive()) {
                    // 拿到数据库里热乎乎的最新用户资料
                    User dbUser = dbUserOpt.get();
                    // 用数据库最新资料拼出一张实时身份卡
                    UserPrincipal livePrincipal = new UserPrincipal(
                            dbUser.getId(),
                            dbUser.getWorkspaceId(),
                            dbUser.getEmail(),
                            dbUser.getFullName(),
                            dbUser.getRole(),
                            dbUser.getDepartment()
                    );
                    // 给用户贴上对应的角色徽章和部门徽章（超管同时拿超管和普通管理员徽章）
                    List<SimpleGrantedAuthority> authorities = dbUser.getRole() == com.enterprise.knowledge.domain.enums.UserRole.GLOBAL_ADMIN
                            ? List.of(
                                    new SimpleGrantedAuthority("ROLE_GLOBAL_ADMIN"),
                                    new SimpleGrantedAuthority("ROLE_ADMIN"),
                                    new SimpleGrantedAuthority("DEPT_" + dbUser.getDepartment().name())
                            )
                            : List.of(
                                    new SimpleGrantedAuthority("ROLE_" + dbUser.getRole().name()),
                                    new SimpleGrantedAuthority("DEPT_" + dbUser.getDepartment().name())
                            );
                    // 把身份卡和权限徽章装进 Spring 认识的“已认证凭证”里
                    var authentication = new UsernamePasswordAuthenticationToken(livePrincipal, null, authorities);
                    // 把这张凭证放进当前请求的随身口袋，后面的代码随时都能认出他
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }
        // 安检结束，放行请求继续往下一关走
        filterChain.doFilter(request, response);
    }
}
