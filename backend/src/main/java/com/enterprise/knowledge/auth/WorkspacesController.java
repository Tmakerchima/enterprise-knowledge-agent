// 声明这个文件属于用户认证与工作空间模块
package com.enterprise.knowledge.auth;

// 引入多租户公司摘要盒、权限保安和 Spring 网页接口注解
import com.enterprise.knowledge.auth.dto.AuthDtos.WorkspaceTenantSummary;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// 全部企业租户列表的接待窗口（给下拉切换公司菜单供数据）
@RestController
@RequestMapping("/api/v1/workspaces")
public class WorkspacesController {

    // 负责查询企业清单和统计数据的业务管家
    private final WorkspaceService workspaceService;
    // 负责确认当前登录身份的保安大叔
    private final AccessControlService accessControl;

    // 构造方法：注入工作空间服务和权限保安
    public WorkspacesController(WorkspaceService workspaceService, AccessControlService accessControl) {
        // 保存工作空间服务
        this.workspaceService = workspaceService;
        // 保存权限检查服务
        this.accessControl = accessControl;
    }

    // 列出当前用户能看到的所有公司空间（超管看全站，普通人只看自家公司）
    @GetMapping
    public ResponseEntity<List<WorkspaceTenantSummary>> listWorkspaces() {
        // 先取出当前登录用户的身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 查出允许访问的公司清单并返回
        return ResponseEntity.ok(workspaceService.listWorkspaces(principal));
    }
}
