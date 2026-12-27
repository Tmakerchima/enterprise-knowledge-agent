package com.enterprise.knowledge.agent;

// 引入智能体 DTO、工具注册表、审批状态枚举、门禁权限服务以及 Spring Web 控制器注解
import com.enterprise.knowledge.agent.dto.AgentDtos.*;
import com.enterprise.knowledge.agent.tool.ToolRegistry;
import com.enterprise.knowledge.domain.enums.ApprovalStatus;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// 智能体运行控制台接口：专门提供任务历史查询、随时暂停中断、断点恢复、工具清单和人工审批接口
@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    // 核心智能体执行引擎服务
    private final AgentExecutionService executionService;
    // 工具注册中心，用来列出所有可用工具及其参数体检表
    private final ToolRegistry toolRegistry;
    // 防重提交幂等服务，保护断点恢复接口不被连点重复跑两遍
    private final IdempotencyService idempotencyService;
    // 识别登录用户身份的门禁服务
    private final AccessControlService accessControl;

    // 构造函数：注入执行引擎、工具中心、幂等服务和门禁服务
    public AgentController(AgentExecutionService executionService,
                           ToolRegistry toolRegistry,
                           IdempotencyService idempotencyService,
                           AccessControlService accessControl) {
        // 保存执行引擎服务引用
        this.executionService = executionService;
        // 保存工具注册表引用
        this.toolRegistry = toolRegistry;
        // 保存幂等服务引用
        this.idempotencyService = idempotencyService;
        // 保存权限服务引用
        this.accessControl = accessControl;
    }

    // GET /api/v1/agent/runs：按最新时间倒序查询智能体运行历史列表（默认取 30 条）
    @GetMapping("/runs")
    public ResponseEntity<List<AgentRunSummary>> listRuns(@RequestParam(defaultValue = "30") int limit) {
        // 验证登录身份并取出当前用户凭据
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回该用户有权查看的智能体任务列表
        return ResponseEntity.ok(executionService.listRuns(principal, limit));
    }

    // GET /api/v1/agent/runs/{runId}：查看单条任务的完整步骤轨迹、检查点和审批卡详情
    @GetMapping("/runs/{runId}")
    public ResponseEntity<AgentRunDetail> getRun(@PathVariable UUID runId) {
        // 验证登录身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回指定任务的完整排错与轨迹详情
        return ResponseEntity.ok(executionService.getRunDetail(principal, runId));
    }

    // POST /api/v1/agent/runs/{runId}/interrupt：对还在运行或等待中的任务按下“礼貌暂停键”
    @PostMapping("/runs/{runId}/interrupt")
    public ResponseEntity<AgentRunDetail> interrupt(@PathVariable UUID runId) {
        // 验证登录身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 触发协作式中断并保存断点快照后返回最新任务状态
        return ResponseEntity.ok(executionService.interruptRun(principal, runId));
    }

    // POST /api/v1/agent/runs/{runId}/resume：从上次保存的检查点继续跑完被中断的任务（支持幂等键）
    @PostMapping("/runs/{runId}/resume")
    public ResponseEntity<ChatAskResponse> resume(
            @PathVariable UUID runId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        // 验证登录身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 拼出当前恢复接口的唯一路径名作为幂等范围
        String endpoint = "POST:/api/v1/agent/runs/" + runId + "/resume";
        // 用任务 ID 作为请求指纹
        String fingerprint = runId.toString();
        // 先检查这个幂等键是不是之前已经恢复过一次
        var replay = idempotencyService.findReplay(
                principal.workspaceId(), principal.userId(), idempotencyKey, endpoint, fingerprint, ChatAskResponse.class);
        // 命中旧记录就直接重放上次结果，不重复执行
        if (replay.isPresent()) {
            // 返回缓存好的状态码与响应体
            return ResponseEntity.status(replay.get().statusCode()).body(replay.get().body());
        }
        // 真正从检查点唤醒并跑完智能体任务
        ChatAskResponse response = executionService.resumeRun(principal, runId);
        // 把恢复结果记入幂等账本，防手抖连点
        idempotencyService.saveRecord(principal.workspaceId(), principal.userId(), idempotencyKey, endpoint, fingerprint, 200, response);
        // 返回恢复完成后的问答结果
        return ResponseEntity.ok(response);
    }

    // GET /api/v1/agent/tools：列出系统里装备的所有工具及它们的 JSON Schema 参数说明书
    @GetMapping("/tools")
    public ResponseEntity<List<ToolDefinitionDto>> listTools() {
        // 确认是已登录用户才允许查看工具清单
        accessControl.requireCurrentUser();
        // 返回全部工具定义列表
        return ResponseEntity.ok(toolRegistry.listDefinitions());
    }

    // GET /api/v1/agent/approvals：列出本公司下的敏感操作审批单（可按状态筛选待审/已批/已驳）
    @GetMapping("/approvals")
    public ResponseEntity<List<ApprovalRequestDto>> listApprovals(
            @RequestParam(value = "status", required = false) ApprovalStatus status
    ) {
        // 验证登录身份
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回符合权限和筛选条件的审批单列表
        return ResponseEntity.ok(executionService.listApprovals(principal, status));
    }

    // POST /api/v1/agent/approvals/{id}/decision：管理员拍板批准或驳回一条敏感操作申请
    @PostMapping("/approvals/{id}/decision")
    public ResponseEntity<ApprovalDecisionResponse> decideApproval(
            @PathVariable UUID id,
            @Valid @RequestBody ApprovalDecisionRequest request
    ) {
        // 验证登录身份（具体 ADMIN 权限会在 executionService 里严格把关）
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 执行审批决定并推进后续工具执行或拒绝流程
        return ResponseEntity.ok(executionService.decideApproval(principal, id, request));
    }
}