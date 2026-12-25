package com.enterprise.knowledge.agent;

import com.enterprise.knowledge.domain.enums.RetrievalMode;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class AgentPlanner {

    private static final Pattern NIGHTS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:晚|夜|nights?)");
    private static final Pattern DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:天|日|days?)");
    private static final Pattern TITLE_QUOTE_PATTERN = Pattern.compile("[《\"“]([^》\"”]{2,80})[》\"”]");

    public record AgentPlan(
            String primaryTool,
            Map<String, Object> toolArguments,
            boolean alsoRunRagSearch,
            String rationale
    ) {}

    public AgentPlan plan(String userMessage, RetrievalMode retrievalMode, int topK) {
        String msg = userMessage == null ? "" : userMessage.trim();
        String lower = msg.toLowerCase(Locale.ROOT);

        // 1. Sensitive Action: Publish Policy Notice (triggers Human-in-the-Loop ADMIN approval)
        if (isPublishNoticeIntent(msg, lower)) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("title", extractNoticeTitle(msg));
            args.put("audience", extractAudience(msg, lower));
            args.put("content", msg.length() >= 5 ? msg : "企业政策通知：" + msg);
            return new AgentPlan(
                    "publish_policy_notice",
                    args,
                    false,
                    "Detected sensitive policy notice publication request; requires schema validation and ADMIN approval."
            );
        }

        // 2. Deterministic Travel Reimbursement Calculator + Grounded Policy Citations
        if (isReimbursementCalcIntent(msg, lower)) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("cityTier", extractCityTier(msg, lower));
            int nights = extractNights(msg);
            args.put("nights", nights);
            int days = extractDays(msg, nights);
            args.put("days", days);
            args.put("roleLevel", isExecutiveRole(msg, lower) ? "EXECUTIVE" : "STANDARD");
            return new AgentPlan(
                    "reimbursement_calculator",
                    args,
                    true,
                    "Detected travel budget calculation request; combining deterministic reimbursement_calculator with rag_search."
            );
        }

        // 3. Knowledge Base Document Catalog inspection
        if (isCatalogIntent(msg, lower)) {
            Map<String, Object> args = new LinkedHashMap<>();
            return new AgentPlan(
                    "document_catalog",
                    args,
                    false,
                    "Detected workspace document catalog listing query."
            );
        }

        // 4. Default Enterprise Knowledge RAG Search
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("query", msg);
        args.put("mode", (retrievalMode != null ? retrievalMode : RetrievalMode.HYBRID).name());
        args.put("topK", Math.max(1, Math.min(20, topK)));
        return new AgentPlan(
                "rag_search",
                args,
                false,
                "Standard enterprise knowledge question; routing through hybrid RBAC-scoped RAG retrieval."
        );
    }

    private boolean isPublishNoticeIntent(String msg, String lower) {
        boolean hasPublishVerb = msg.contains("发布") || msg.contains("群发") || msg.contains("发送") || lower.contains("publish");
        boolean hasNoticeNoun = msg.contains("通知") || msg.contains("公告") || msg.contains("制度更新") || lower.contains("notice") || lower.contains("announcement");
        return hasPublishVerb && hasNoticeNoun;
    }

    private boolean isReimbursementCalcIntent(String msg, String lower) {
        boolean hasCalcVerb = msg.contains("计算") || msg.contains("算一下") || msg.contains("预算") || msg.contains("总共")
                || lower.contains("calculate") || lower.contains("budget");
        boolean hasTravelDomain = msg.contains("出差") || msg.contains("差旅") || msg.contains("住宿") || msg.contains("餐补")
                || msg.contains("晚") || lower.contains("travel") || lower.contains("reimbursement");
        return hasCalcVerb && hasTravelDomain;
    }

    private boolean isCatalogIntent(String msg, String lower) {
        return msg.contains("有哪些文档") || msg.contains("文档列表") || msg.contains("知识库目录")
                || msg.contains("列出所有文档") || msg.contains("列出文档") || msg.contains("多少份文档")
                || lower.contains("list documents") || lower.contains("document catalog");
    }

    private String extractCityTier(String msg, String lower) {
        if (msg.contains("新一线") || msg.contains("省会") || msg.contains("杭州") || msg.contains("成都")
                || msg.contains("南京") || msg.contains("武汉") || msg.contains("西安") || msg.contains("苏州")
                || lower.contains("new_tier_1")) {
            return "NEW_TIER_1";
        }
        if (msg.contains("一线") || msg.contains("北京") || msg.contains("上海") || msg.contains("广州")
                || msg.contains("深圳") || msg.contains("北上广深") || lower.contains("tier_1")) {
            return "TIER_1";
        }
        return "OTHER";
    }

    private int extractNights(String msg) {
        Matcher m = NIGHTS_PATTERN.matcher(msg);
        if (m.find()) {
            return Math.max(1, Math.min(60, Integer.parseInt(m.group(1))));
        }
        Matcher d = DAYS_PATTERN.matcher(msg);
        if (d.find()) {
            return Math.max(1, Math.min(60, Integer.parseInt(d.group(1))));
        }
        return 2;
    }

    private int extractDays(String msg, int nights) {
        Matcher d = DAYS_PATTERN.matcher(msg);
        if (d.find()) {
            return Math.max(1, Math.min(61, Integer.parseInt(d.group(1))));
        }
        return nights;
    }

    private boolean isExecutiveRole(String msg, String lower) {
        return msg.contains("高管") || msg.contains("总监") || msg.contains("VP")
                || lower.contains("executive") || lower.contains("director");
    }

    private String extractNoticeTitle(String msg) {
        Matcher m = TITLE_QUOTE_PATTERN.matcher(msg);
        if (m.find()) {
            return m.group(1).trim();
        }
        if (msg.contains("差旅")) {
            return "差旅报销标准更新通知";
        }
        if (msg.contains("考勤") || msg.contains("休假")) {
            return "员工考勤与休假政策通知";
        }
        if (msg.contains("安全") || msg.contains("密码")) {
            return "企业信息安全合规通知";
        }
        return "企业制度政策更新通知";
    }

    private String extractAudience(String msg, String lower) {
        if (msg.contains("仅管理员") || msg.contains("管理层") || lower.contains("admin_only")) {
            return "ADMIN_ONLY";
        }
        if (msg.contains("财务") || lower.contains("finance")) {
            return "FINANCE";
        }
        return "ALL_EMPLOYEES";
    }
}
