package com.enterprise.knowledge.security;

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

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            Optional<UserPrincipal> parsed = jwtService.parseToken(token);
            if (parsed.isPresent()) {
                UserPrincipal tokenPrincipal = parsed.get();
                // Reload active user state from DB so role/department/active updates take effect immediately
                Optional<User> dbUserOpt = userRepository.findByIdAndWorkspaceId(
                        tokenPrincipal.userId(), tokenPrincipal.workspaceId());
                if (dbUserOpt.isPresent() && dbUserOpt.get().isActive()) {
                    User dbUser = dbUserOpt.get();
                    UserPrincipal livePrincipal = new UserPrincipal(
                            dbUser.getId(),
                            dbUser.getWorkspaceId(),
                            dbUser.getEmail(),
                            dbUser.getFullName(),
                            dbUser.getRole(),
                            dbUser.getDepartment()
                    );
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
                    var authentication = new UsernamePasswordAuthenticationToken(livePrincipal, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
