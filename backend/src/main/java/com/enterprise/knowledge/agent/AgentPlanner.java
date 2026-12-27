package com.enterprise.knowledge.agent;

// 引入检索模式枚举、Spring 组件注解以及正则和集合工具类
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 智能体大脑规划器：读懂用户的自然语言提问，决定该挑哪把工具（发通知/算报销/查目录/搜知识库）并帮它填好参数
@Component
public class AgentPlanner {

    // 从提问里抓取“住几晚/几夜/nights”数字的正则表达式
    private static final Pattern NIGHTS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:晚|夜|nights?)");
    // 从提问里抓取“出差几天/几日/days”数字的正则表达式
    private static final Pattern DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:天|日|days?)");
    // 从书名号《...》或双引号“...”里抓取通知标题的正则表达式
    private static final Pattern TITLE_QUOTE_PATTERN = Pattern.compile("[《\"“]([^》\"”]{2,80})[》\"”]");

    // 规划器产出的作战方案：主工具名、提取好的参数包、是否顺带查知识库，以及选择理由
    public record AgentPlan(
            // 本次打算优先调用的主工具名
            String primaryTool,
            // 已经帮工具从提问里提炼好的参数键值表
            Map<String, Object> toolArguments,
            // 跑完主工具后要不要顺便跑一次知识库检索补充依据（如算完差旅预算附上制度出处）
            boolean alsoRunRagSearch,
            // 记录为什么选这套方案的说明，写入轨迹方便透明审计
            String rationale
    ) {}

    // 核心规划入口：看懂用户这句话的意图，给出最稳妥的执行方案
    public AgentPlan plan(String userMessage, RetrievalMode retrievalMode, int topK) {
        // 清理首尾空格，防止空指针
        String msg = userMessage == null ? "" : userMessage.trim();
        // 准备小写副本方便匹配英文关键词
        String lower = msg.toLowerCase(Locale.ROOT);

        // 优先级 1：识别敏感操作——要发布政策通知/公告（会触发人工管理员审批门控！）
        if (isPublishNoticeIntent(msg, lower)) {
            // 准备发通知工具的参数包
            Map<String, Object> args = new LinkedHashMap<>();
            // 提取或推断通知标题
            args.put("title", extractNoticeTitle(msg));
            // 提取受众范围（全员/财务/仅管理员）
            args.put("audience", extractAudience(msg, lower));
            // 提取正文（太短就补一句默认前缀满足最低长度校验）
            args.put("content", msg.length() >= 5 ? msg : "企业政策通知：" + msg);
            // 返回调用 publish_policy_notice 敏感工具的计划
            return new AgentPlan(
                    "publish_policy_notice",
                    args,
                    false,
                    "Detected sensitive policy notice publication request; requires schema validation and ADMIN approval."
            );
        }

        // 优先级 2：识别差旅报销计算意图——调用精准计算器，并顺便搜出差旅制度原文当依据
        if (isReimbursementCalcIntent(msg, lower)) {
            // 准备差旅报销计算器的参数包
            Map<String, Object> args = new LinkedHashMap<>();
            // 识别城市级别（一线/新一线/其他）
            args.put("cityTier", extractCityTier(msg, lower));
            // 提取住宿晚数
            int nights = extractNights(msg);
            // 放入晚数参数
            args.put("nights", nights);
            // 提取出差天数（没写天数时默认等于晚数）
            int days = extractDays(msg, nights);
            // 放入天数参数
            args.put("days", days);
            // 判断是不是高管/总监级，决定餐宿标准档位
            args.put("roleLevel", isExecutiveRole(msg, lower) ? "EXECUTIVE" : "STANDARD");
            // 返回“计算器 + 顺带检索差旅政策”的双组合方案
            return new AgentPlan(
                    "reimbursement_calculator",
                    args,
                    true,
                    "Detected travel budget calculation request; combining deterministic reimbursement_calculator with rag_search."
            );
        }

        // 优先级 3：识别查看文档清单意图——直接调用知识库目录工具列出有权看的文档
        if (isCatalogIntent(msg, lower)) {
            // 目录工具不需要必填参数，给个空参数包即可
            Map<String, Object> args = new LinkedHashMap<>();
            // 返回调用 document_catalog 工具的计划
            return new AgentPlan(
                    "document_catalog",
                    args,
                    false,
                    "Detected workspace document catalog listing query."
            );
        }

        // 优先级 4（默认路线）：普通企业知识库问答，走混合权限过滤的 RAG 检索
        Map<String, Object> args = new LinkedHashMap<>();
        // 把用户的原问题原封不动传给知识检索工具
        args.put("query", msg);
        // 填入检索模式（缺省默认 HYBRID 混合检索）
        args.put("mode", (retrievalMode != null ? retrievalMode : RetrievalMode.HYBRID).name());
        // 把返回条数限制在 1 到 20 之间
        args.put("topK", Math.max(1, Math.min(20, topK)));
        // 返回标准 RAG 检索执行方案
        return new AgentPlan(
                "rag_search",
                args,
                false,
                "Standard enterprise knowledge question; routing through hybrid RBAC-scoped RAG retrieval."
        );
    }

    // 判断用户是不是在要求“发布/群发 + 通知/公告”
    private boolean isPublishNoticeIntent(String msg, String lower) {
        // 检测发布类动作词
        boolean hasPublishVerb = msg.contains("发布") || msg.contains("群发") || msg.contains("发送") || lower.contains("publish");
        // 检测通知公告类名词
        boolean hasNoticeNoun = msg.contains("通知") || msg.contains("公告") || msg.contains("制度更新") || lower.contains("notice") || lower.contains("announcement");
        // 动作和名词同时出现才触发敏感发通知流程
        return hasPublishVerb && hasNoticeNoun;
    }

    // 判断用户是不是在让系统帮忙算一笔出差报销预算
    private boolean isReimbursementCalcIntent(String msg, String lower) {
        // 检测计算/算账/预算类动词
        boolean hasCalcVerb = msg.contains("计算") || msg.contains("算一下") || msg.contains("预算") || msg.contains("总共")
                || lower.contains("calculate") || lower.contains("budget");
        // 检测出差/住宿/餐补类场景词
        boolean hasTravelDomain = msg.contains("出差") || msg.contains("差旅") || msg.contains("住宿") || msg.contains("餐补")
                || msg.contains("晚") || lower.contains("travel") || lower.contains("reimbursement");
        // 既要算账又是出差场景才启用报销计算器
        return hasCalcVerb && hasTravelDomain;
    }

    // 判断用户是不是在问“知识库里到底有哪些文档/一共几份文件”
    private boolean isCatalogIntent(String msg, String lower) {
        // 命中任意常见的中英文查目录说法就返回 true
        return msg.contains("有哪些文档") || msg.contains("文档列表") || msg.contains("知识库目录")
                || msg.contains("列出所有文档") || msg.contains("列出文档") || msg.contains("多少份文档")
                || lower.contains("list documents") || lower.contains("document catalog");
    }

    // 从城市名或关键词推断出差城市的报销档位（新一线 / 一线 / 其他城市）
    private String extractCityTier(String msg, String lower) {
        // 先检查新一线与常见省会城市（必须放一线前面，免得“新一线”被“一线”误抓）
        if (msg.contains("新一线") || msg.contains("省会") || msg.contains("杭州") || msg.contains("成都")
                || msg.contains("南京") || msg.contains("武汉") || msg.contains("西安") || msg.contains("苏州")
                || lower.contains("new_tier_1")) {
            // 返回新一线档位代码
            return "NEW_TIER_1";
        }
        // 再检查北上广深等一线城市
        if (msg.contains("一线") || msg.contains("北京") || msg.contains("上海") || msg.contains("广州")
                || msg.contains("深圳") || msg.contains("北上广深") || lower.contains("tier_1")) {
            // 返回一线城市档位代码
            return "TIER_1";
        }
        // 其他城市统一归入 OTHER 档位
        return "OTHER";
    }

    // 从提问里抠出住宿晚数（没写晚数时退而看天数，再没写默认算 2 晚）
    private int extractNights(String msg) {
        // 优先找明确的“X 晚 / X 夜”
        Matcher m = NIGHTS_PATTERN.matcher(msg);
        // 找到就限制在 1~60 晚的合理区间返回
        if (m.find()) {
            // 解析晚数并防越界
            return Math.max(1, Math.min(60, Integer.parseInt(m.group(1))));
        }
        // 没写晚数时退而找“X 天”代替
        Matcher d = DAYS_PATTERN.matcher(msg);
        // 找到天数也限制在 1~60 之间
        if (d.find()) {
            // 解析天数当作晚数
            return Math.max(1, Math.min(60, Integer.parseInt(d.group(1))));
        }
        // 实在没提数字就友好默认 2 晚
        return 2;
    }

    // 从提问里抠出出差总天数（没写天数时默认等于住宿晚数）
    private int extractDays(String msg, int nights) {
        // 寻找明确的“X 天 / X 日”
        Matcher d = DAYS_PATTERN.matcher(msg);
        // 找到就限制在 1~61 天之间返回
        if (d.find()) {
            // 解析天数并防越界
            return Math.max(1, Math.min(61, Integer.parseInt(d.group(1))));
        }
        // 没单独写天数就直接按晚数算
        return nights;
    }

    // 判断出差人是不是高管或总监级员工
    private boolean isExecutiveRole(String msg, String lower) {
        // 提到高管、总监、VP 或对应英文就判定为高管档位
        return msg.contains("高管") || msg.contains("总监") || msg.contains("VP")
                || lower.contains("executive") || lower.contains("director");
    }

    // 从提问里尽量提取优雅的通知标题（优先取书名号/引号里的字，否则按主题自动起个贴切标题）
    private String extractNoticeTitle(String msg) {
        // 优先匹配《...》或“...”里的明确标题
        Matcher m = TITLE_QUOTE_PATTERN.matcher(msg);
        // 提取到了就直接用
        if (m.find()) {
            // 去掉首尾空白返回
            return m.group(1).trim();
        }
        // 提到差旅就起差旅相关标题
        if (msg.contains("差旅")) {
            // 返回差旅通知标题
            return "差旅报销标准更新通知";
        }
        // 提到考勤或休假就起休假考勤标题
        if (msg.contains("考勤") || msg.contains("休假")) {
            // 返回考勤休假通知标题
            return "员工考勤与休假政策通知";
        }
        // 提到安全或密码就起信息安全标题
        if (msg.contains("安全") || msg.contains("密码")) {
            // 返回信息安全通知标题
            return "企业信息安全合规通知";
        }
        // 其他主题给一个通用的企业制度更新标题
        return "企业制度政策更新通知";
    }

    // 判断这条政策通知打算发给哪些人看（仅管理员 / 财务部 / 全体员工）
    private String extractAudience(String msg, String lower) {
        // 提到管理层或仅管理员就限制为 ADMIN_ONLY
        if (msg.contains("仅管理员") || msg.contains("管理层") || lower.contains("admin_only")) {
            // 返回仅管理员可见
            return "ADMIN_ONLY";
        }
        // 提到财务就发给 FINANCE 部门
        if (msg.contains("财务") || lower.contains("finance")) {
            // 返回财务受众
            return "FINANCE";
        }
        // 默认面向全体员工发布
        return "ALL_EMPLOYEES";
    }
}