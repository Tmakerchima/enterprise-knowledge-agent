// 声明这个文件属于用户注册、登录和认证模块
package com.enterprise.knowledge.auth;

// 引入认证数据盒子、权限保安、参数校验和 Spring 网页接口注解
import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// 前台接待处：专门接待注册、登录、查“我是谁”和演示模式请求
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    // 真正负责办理注册登录手续的业务管家
    private final AuthService authService;
    // 负责检查来访者身份卡的保安大叔
    private final AccessControlService accessControl;

    // 构造方法：把认证管家和保安大叔请到前台上班
    public AuthController(AuthService authService, AccessControlService accessControl) {
        // 保存认证服务
        this.authService = authService;
        // 保存权限检查服务
        this.accessControl = accessControl;
    }

    // 注册新公司和首个管理员账号的接口（POST /api/v1/auth/register）
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        // 办理注册并返回 201 创建成功状态码和全新通行证
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    // 用邮箱和密码登录领通行证的接口（POST /api/v1/auth/login）
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        // 核对账号密码并返回 200 成功结果和电子通行证
        return ResponseEntity.ok(authService.login(request));
    }

    // 查询当前登录用户自己资料的接口（GET /api/v1/auth/me）
    @GetMapping("/me")
    public ResponseEntity<MeResponse> me() {
        // 先让保安确认你确实登录了，拿出你的身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 去查你的最新个人资料和公司信息并打包返回
        return ResponseEntity.ok(authService.me(principal));
    }

    // 查询体验样板间（演示模式）有没有开启的接口（GET /api/v1/auth/demo-status）
    @GetMapping("/demo-status")
    public ResponseEntity<DemoStatusResponse> demoStatus() {
        // 返回是否允许一键体验及演示账号清单
        return ResponseEntity.ok(authService.demoStatus());
    }
}
