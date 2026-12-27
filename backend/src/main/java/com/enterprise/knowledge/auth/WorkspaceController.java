// 声明这个文件属于用户认证与工作空间模块
package com.enterprise.knowledge.auth;

// 引入数据盒子、安全保安、参数校验和 Spring 网页接口注解
import com.enterprise.knowledge.auth.dto.AuthDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// 公司空间和员工花名册的前台接待窗口
@RestController
@RequestMapping("/api/v1/workspace")
public class WorkspaceController {

    // 负责查询公司信息和增改员工的业务管家
    private final WorkspaceService workspaceService;
    // 负责核验当前来访者身份的保安大叔
    private final AccessControlService accessControl;

    // 构造方法：注入工作空间服务和权限保安
    public WorkspaceController(WorkspaceService workspaceService, AccessControlService accessControl) {
        // 保存工作空间服务
        this.workspaceService = workspaceService;
        // 保存权限检查服务
        this.accessControl = accessControl;
    }

    // 查看当前公司空间详情的接口（GET /api/v1/workspace）
    @GetMapping
    public ResponseEntity<WorkspaceDetail> getWorkspace() {
        // 先验证登录并取出当前用户身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回该公司的人数、文档数等详细信息
        return ResponseEntity.ok(workspaceService.getWorkspace(principal));
    }

    // 查看公司成员花名册的接口（GET /api/v1/workspace/users）
    @GetMapping("/users")
    public ResponseEntity<List<UserProfile>> listUsers() {
        // 先验证登录并取出身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回有权查看的员工清单
        return ResponseEntity.ok(workspaceService.listUsers(principal));
    }

    // 管理员在公司里新增一位员工账号的接口（POST /api/v1/workspace/users）
    @PostMapping("/users")
    public ResponseEntity<UserProfile> createUser(@Valid @RequestBody CreateUserRequest request) {
        // 先验证登录并取出操作者的身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 创建新员工并返回 201 创建成功和新员工资料
        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceService.createUser(principal, request));
    }

    // 管理员修改员工姓名、角色、部门或封禁状态的接口（PATCH /api/v1/workspace/users/{id}）
    @PatchMapping("/users/{id}")
    public ResponseEntity<UserProfile> updateUser(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        // 先验证登录并取出操作者的身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行修改并返回更新后的员工档案
        return ResponseEntity.ok(workspaceService.updateUser(principal, id, request));
    }
}
