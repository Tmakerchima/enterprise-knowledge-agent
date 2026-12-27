// 声明这个文件属于系统配置模块
package com.enterprise.knowledge.config;

// 引入错误返回格式、JWT 安检员、JSON 工具和 Spring 安全规则组件
import com.enterprise.knowledge.common.dto.ErrorResponse;
import com.enterprise.knowledge.security.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

// 全站安全总闸门：规定哪些门免票进、哪些门要验票、密码怎么加密、允许谁跨域访问
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // 负责每次请求验票的 JWT 安检员
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    // 读取前端允许访问域名等系统设置
    private final AppProperties appProperties;
    // 用来把错误对象转成 JSON 文本的工具
    private final ObjectMapper objectMapper;

    // 构造方法：把安检员、配置对象和 JSON 工具注入进来
    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          AppProperties appProperties,
                          ObjectMapper objectMapper) {
        // 保存 JWT 过滤器
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        // 保存系统配置
        this.appProperties = appProperties;
        // 保存 JSON 转换器
        this.objectMapper = objectMapper;
    }

    // 组装一整套大门安检流程链，规定每个网址的放行规则
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // 开始逐条配置 HTTP 安全规则
        http
                // 关闭传统表单防伪校验（因为我们用 JWT 通行证，不用浏览器 Cookie）
                .csrf(AbstractHttpConfigurer::disable)
                // 开启跨域放行规则，允许前端网页正常来找后端要数据
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // 采用无状态模式：服务器不记会话小本本，每次全凭 JWT 通行证认人
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 规定哪些接口可以免登录直接进，哪些必须先验票
                .authorizeHttpRequests(auth -> auth
                        // 放行异步流式推送和内部错误转发请求，防止聊天流被误拦
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        // 放行浏览器发来的 OPTIONS 跨域探路请求
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // 放行健康检查接口，让运维和监控随时探活
                        .requestMatchers("/api/health", "/actuator/health", "/actuator/info").permitAll()
                        // 放行注册、登录和演示状态查询接口，没登录也能进这些门
                        .requestMatchers("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/demo-status").permitAll()
                        // 其他所有 /api/v1/ 业务接口都必须出示有效通行证
                        .requestMatchers("/api/v1/**").authenticated()
                        // 其余静态页面或非 API 路径默认放行
                        .anyRequest().permitAll()
                )
                // 定制没登录或没权限时的友好 JSON 报错格式
                .exceptionHandling(ex -> ex
                        // 没带通行证或通行证失效时，返回 401 未认证 JSON
                        .authenticationEntryPoint((request, response, authException) -> {
                            // 设置 HTTP 状态码为 401
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            // 告诉浏览器返回的内容是 JSON 格式
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            // 组装标准化的未登录错误提示信封
                            ErrorResponse body = ErrorResponse.of(
                                    HttpStatus.UNAUTHORIZED.value(),
                                    HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                                    "UNAUTHORIZED",
                                    "Missing or invalid Bearer authentication token",
                                    request.getRequestURI()
                            );
                            // 把错误信息写成 JSON 发回给前端
                            objectMapper.writeValue(response.getOutputStream(), body);
                        })
                        // 虽然登录了但权限不够时，返回 403 禁止访问 JSON
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            // 设置 HTTP 状态码为 403
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            // 告诉浏览器返回内容是 JSON 格式
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            // 组装标准化的权限不足错误信封
                            ErrorResponse body = ErrorResponse.of(
                                    HttpStatus.FORBIDDEN.value(),
                                    HttpStatus.FORBIDDEN.getReasonPhrase(),
                                    "FORBIDDEN",
                                    "Insufficient permissions for this resource",
                                    request.getRequestURI()
                            );
                            // 把 403 错误写成 JSON 发回给前端
                            objectMapper.writeValue(response.getOutputStream(), body);
                        })
                )
                // 把我们的 JWT 安检员安排在默认用户名密码安检之前站岗
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        // 建造并返回这套完整的安全规则链
        return http.build();
    }

    // 把密码放进 BCrypt 加密绞肉机里单向加密，存进数据库别人也看不懂
    @Bean
    public PasswordEncoder passwordEncoder() {
        // 返回业内标准的 BCrypt 密码加密器
        return new BCryptPasswordEncoder();
    }

    // 制定跨域白名单：决定哪些网址的前端页面可以来调用我们的后端接口
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        // 新建一份跨域放行规则表
        CorsConfiguration config = new CorsConfiguration();
        // 从配置文件读取允许来访的前端网址白名单
        config.setAllowedOrigins(appProperties.getCors().getAllowedOriginList());
        // 允许前端使用的 HTTP 请求动作（增删改查和探路）
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // 允许前端携带任意请求头（比如带通行证的 Authorization）
        config.setAllowedHeaders(List.of("*"));
        // 允许前端代码读取响应里的幂等键和请求追踪号
        config.setExposedHeaders(List.of("Idempotency-Key", "X-Request-Id"));
        // 允许跨域请求携带身份凭证
        config.setAllowCredentials(true);
        // 浏览器探路成功后把结果缓存 3600 秒（1 小时），省得反复问
        config.setMaxAge(3600L);

        // 创建一个按路径匹配跨域规则的管理器
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // 把这份跨域规则套用到全站所有路径上
        source.registerCorsConfiguration("/**", config);
        // 返回建好的跨域规则源
        return source;
    }
}
