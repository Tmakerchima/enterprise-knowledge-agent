// 声明这个文件属于管理后台与统计分析模块
package com.enterprise.knowledge.admin;

// 引入后台响应数据盒、权限保安和 Spring 网页接口注解
import com.enterprise.knowledge.admin.dto.AdminDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// 后台管理驾驶舱的接待窗口：提供总览数据、搜索日志、费用账单和质量评测
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    // 负责算账和统计各种数据的会计师
    private final AdminAnalyticsService analyticsService;
    // 负责给 AI 知识库出考卷打分的监考老师
    private final RagEvaluationService evaluationService;
    // 负责验证当前登录身份的保安大叔
    private final AccessControlService accessControl;

    // 构造方法：把统计服务、评测服务和权限保安注入进来
    public AdminController(AdminAnalyticsService analyticsService,
                           RagEvaluationService evaluationService,
                           AccessControlService accessControl) {
        // 保存统计服务
        this.analyticsService = analyticsService;
        // 保存评测服务
        this.evaluationService = evaluationService;
        // 保存权限检查服务
        this.accessControl = accessControl;
    }

    // 获取管理首页大屏统计总览（GET /api/v1/admin/overview）
    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewResponse> overview() {
        // 先确认用户已登录并拿到身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 返回对应权限范围的统计大盘数字
        return ResponseEntity.ok(analyticsService.getOverview(principal));
    }

    // 获取最近的知识库搜索日志（GET /api/v1/admin/retrieval-logs?limit=50）
    @GetMapping("/retrieval-logs")
    public ResponseEntity<List<RetrievalLogDto>> retrievalLogs(@RequestParam(defaultValue = "50") int limit) {
        // 先确认用户已登录并拿到身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 查询并返回最近的搜索记录列表
        return ResponseEntity.ok(analyticsService.getRetrievalLogs(principal, limit));
    }

    // 获取 AI 调用 token 消耗和估算花费账单（GET /api/v1/admin/usage?limit=50）
    @GetMapping("/usage")
    public ResponseEntity<AdminUsageResponse> usage(@RequestParam(defaultValue = "50") int limit) {
        // 先确认用户已登录并拿到身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 查询并返回 AI 用量报表
        return ResponseEntity.ok(analyticsService.getUsage(principal, limit));
    }

    // 立刻运行一次 RAG 答题准确率和防越权泄漏体检考卷（GET /api/v1/admin/evaluation）
    @GetMapping("/evaluation")
    public ResponseEntity<EvaluationReportResponse> evaluation() {
        // 先确认用户已登录并拿到身份卡
        UserPrincipal principal = accessControl.requireCurrentUser();
        // 让监考老师跑一遍全套考题并交出成绩单
        return ResponseEntity.ok(evaluationService.runEvaluationForAdmin(principal));
    }
}
