package com.enterprise.knowledge.agent;

// 引入智能体对话 DTO、门禁权限服务和 Spring Web 控制器注解
import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// 历史对话管理前台接口：管会话列表、开新对话、看详情、改标题和删除旧对话
@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    // 负责读写会话与消息的聊天业务服务
    private final ChatService chatService;
    // 负责识别当前登录员工身份的门禁服务
    private final AccessControlService accessControl;

    // 构造函数：注入聊天服务和权限门禁服务
    public ConversationController(ChatService chatService, AccessControlService accessControl) {
        // 保存聊天服务引用
        this.chatService = chatService;
        // 保存权限服务引用
        this.accessControl = accessControl;
    }

    // GET /api/v1/conversations：列出当前登录用户在本公司下的全部历史对话
    @GetMapping
    public ResponseEntity<List<ConversationSummary>> list() {
        // 先验证登录身份并拿到当前用户凭据
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 查询并返回该用户的对话列表
        return ResponseEntity.ok(chatService.listConversations(principal));
    }

    // POST /api/v1/conversations：新建一场空白对话，返回 201 Created
    @PostMapping
    public ResponseEntity<ConversationSummary> create(@RequestBody(required = false) CreateConversationRequest request) {
        // 获取当前登录用户身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 创建新对话并返回 201 状态码和对话摘要
        return ResponseEntity.status(HttpStatus.CREATED).body(chatService.createConversation(principal, request));
    }

    // GET /api/v1/conversations/{id}：点开某一场对话，加载它的全部历史消息和引用卡片
    @GetMapping("/{id}")
    public ResponseEntity<ConversationDetail> get(@PathVariable UUID id) {
        // 获取当前登录用户身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 核验归属权后返回对话完整历史
        return ResponseEntity.ok(chatService.getConversation(principal, id));
    }

    // PATCH /api/v1/conversations/{id}：给某一场对话重命名
    @PatchMapping("/{id}")
    public ResponseEntity<ConversationSummary> update(@PathVariable UUID id,
                                                      @Valid @RequestBody UpdateConversationRequest request) {
        // 获取当前登录用户身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 修改标题并返回最新摘要
        return ResponseEntity.ok(chatService.updateConversation(principal, id, request));
    }

    // DELETE /api/v1/conversations/{id}：彻底删除某一场对话及其聊天记录，返回 204 无内容
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        // 获取当前登录用户身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行带租户隔离校验的删除操作
        chatService.deleteConversation(principal, id);
        // 返回 204 No Content 表示删除成功
        return ResponseEntity.noContent().build();
    }
}