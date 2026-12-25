package com.enterprise.knowledge.auth;

import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final AccessControlService accessControl;

    public AuthController(AuthService authService, AccessControlService accessControl) {
        this.authService = authService;
        this.accessControl = accessControl;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<MeResponse> me() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(authService.me(principal));
    }

    @GetMapping("/demo-status")
    public ResponseEntity<DemoStatusResponse> demoStatus() {
        return ResponseEntity.ok(authService.demoStatus());
    }
}
