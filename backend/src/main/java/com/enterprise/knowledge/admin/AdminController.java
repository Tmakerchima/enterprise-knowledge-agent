package com.enterprise.knowledge.admin;

import com.enterprise.knowledge.admin.dto.AdminDtos.*;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminAnalyticsService analyticsService;
    private final RagEvaluationService evaluationService;
    private final AccessControlService accessControl;

    public AdminController(AdminAnalyticsService analyticsService,
                           RagEvaluationService evaluationService,
                           AccessControlService accessControl) {
        this.analyticsService = analyticsService;
        this.evaluationService = evaluationService;
        this.accessControl = accessControl;
    }

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewResponse> overview() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(analyticsService.getOverview(principal));
    }

    @GetMapping("/retrieval-logs")
    public ResponseEntity<List<RetrievalLogDto>> retrievalLogs(@RequestParam(defaultValue = "50") int limit) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(analyticsService.getRetrievalLogs(principal, limit));
    }

    @GetMapping("/usage")
    public ResponseEntity<AdminUsageResponse> usage(@RequestParam(defaultValue = "50") int limit) {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(analyticsService.getUsage(principal, limit));
    }

    @GetMapping("/evaluation")
    public ResponseEntity<EvaluationReportResponse> evaluation() {
        UserPrincipal principal = accessControl.requireCurrentUser();
        return ResponseEntity.ok(evaluationService.runEvaluationForAdmin(principal));
    }
}
