package com.enterprise.knowledge.rag;

// 引入 Spring 组件注解和常用集合类
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Lightweight CN->EN enterprise domain glossary expander used at query time so Chinese
 * questions accurately retrieve official English policy clauses (e.g., Apple Business Conduct,
 * GitLab Handbook, Google Code of Conduct, Basecamp Handbook, Netflix Culture Memo)
 * under both local-test and multilingual vector/BM25 retrieval.
 */
// 中英双语查询扩展小词典：用户用中文提问时自动补上对应英文关键词，轻松搜出苹果、谷歌等英文原版手册条款
@Component
public class BilingualQueryExpander {

    // 存放常见企业制度中文词到英文同义词组的对照词表
    private static final Map<String, List<String>> CN_TO_EN_GLOSSARY = new LinkedHashMap<>();

    // 类加载时一次性把企业高频双语术语词典填满
    static {
        // 利益冲突 -> conflict of interest
        CN_TO_EN_GLOSSARY.put("利益冲突", List.of("conflict", "conflicts", "interest"));
        // 礼品 -> gift / entertainment / hospitality
        CN_TO_EN_GLOSSARY.put("礼品", List.of("gift", "gifts", "entertainment", "hospitality"));
        // 礼物 -> gift / gifts
        CN_TO_EN_GLOSSARY.put("礼物", List.of("gift", "gifts"));
        // 馈赠 -> gift / hospitality
        CN_TO_EN_GLOSSARY.put("馈赠", List.of("gift", "gifts", "hospitality"));
        // 招待 -> entertainment / meals / hospitality
        CN_TO_EN_GLOSSARY.put("招待", List.of("entertainment", "meals", "hospitality"));
        // 反贿赂 -> bribery / anti-corruption
        CN_TO_EN_GLOSSARY.put("反贿赂", List.of("bribery", "corruption", "anti-corruption"));
        // 贿赂 -> bribery / corruption
        CN_TO_EN_GLOSSARY.put("贿赂", List.of("bribery", "corruption"));
        // 商业行为 -> business conduct / ethics
        CN_TO_EN_GLOSSARY.put("商业行为", List.of("business", "conduct", "ethics"));
        // 行为准则 -> conduct / ethics / compliance
        CN_TO_EN_GLOSSARY.put("行为准则", List.of("conduct", "ethics", "compliance"));
        // 远程办公 -> remote / all-remote / asynchronous
        CN_TO_EN_GLOSSARY.put("远程办公", List.of("remote", "all-remote", "asynchronous"));
        // 远程 -> remote / all-remote
        CN_TO_EN_GLOSSARY.put("远程", List.of("remote", "all-remote"));
        // 差旅 -> travel / expense / lodging / hotel
        CN_TO_EN_GLOSSARY.put("差旅", List.of("travel", "expense", "expenses", "lodging", "hotel"));
        // 出差 -> travel / expense / hotel
        CN_TO_EN_GLOSSARY.put("出差", List.of("travel", "expense", "hotel"));
        // 报销 -> expense / reimbursement / receipt
        CN_TO_EN_GLOSSARY.put("报销", List.of("expense", "expenses", "reimbursement", "receipt"));
        // 年假 -> vacation / pto / leave
        CN_TO_EN_GLOSSARY.put("年假", List.of("vacation", "pto", "time off", "leave"));
        // 带薪休假 -> pto / paid time off / vacation
        CN_TO_EN_GLOSSARY.put("带薪休假", List.of("pto", "paid time off", "vacation", "leave"));
        // 休假 -> vacation / leave / pto
        CN_TO_EN_GLOSSARY.put("休假", List.of("vacation", "leave", "pto", "time off"));
        // 假期 -> vacation / leave / holiday / pto
        CN_TO_EN_GLOSSARY.put("假期", List.of("vacation", "leave", "holiday", "pto"));
        // 育儿假 -> parental / maternity / paternity leave
        CN_TO_EN_GLOSSARY.put("育儿假", List.of("parental", "maternity", "paternity", "leave"));
        // 病假 -> sick / medical leave
        CN_TO_EN_GLOSSARY.put("病假", List.of("sick", "medical", "leave"));
        // 福利 -> benefits / perks
        CN_TO_EN_GLOSSARY.put("福利", List.of("benefits", "perks"));
        // 薪酬 -> compensation / salary / pay
        CN_TO_EN_GLOSSARY.put("薪酬", List.of("compensation", "salary", "pay"));
        // 入职 -> onboarding / getting started
        CN_TO_EN_GLOSSARY.put("入职", List.of("onboarding", "getting started"));
        // 绩效 -> performance / feedback / review
        CN_TO_EN_GLOSSARY.put("绩效", List.of("performance", "feedback", "review"));
        // 企业文化 -> culture / values / principles
        CN_TO_EN_GLOSSARY.put("企业文化", List.of("culture", "values", "principles"));
        // 价值观 -> values / principles / culture
        CN_TO_EN_GLOSSARY.put("价值观", List.of("values", "principles", "culture"));
        // 领导力准则 -> leadership principles
        CN_TO_EN_GLOSSARY.put("领导力准则", List.of("leadership", "principles"));
        // 信息安全 -> security / zero trust / access
        CN_TO_EN_GLOSSARY.put("信息安全", List.of("security", "zero trust", "access"));
        // 零信任 -> zero trust / security
        CN_TO_EN_GLOSSARY.put("零信任", List.of("zero trust", "security"));
        // 密码 -> password / authentication / security
        CN_TO_EN_GLOSSARY.put("密码", List.of("password", "authentication", "security"));
        // 故障 -> incident / outage / escalation
        CN_TO_EN_GLOSSARY.put("故障", List.of("incident", "outage", "escalation"));
        // 事故 -> incident / response / postmortem
        CN_TO_EN_GLOSSARY.put("事故", List.of("incident", "response", "postmortem"));
        // 代码评审 -> code review / review / cl
        CN_TO_EN_GLOSSARY.put("代码评审", List.of("code review", "review", "cl"));
        // 代码审查 -> code review / review
        CN_TO_EN_GLOSSARY.put("代码审查", List.of("code review", "review"));
        // 保密 -> confidential / proprietary
        CN_TO_EN_GLOSSARY.put("保密", List.of("confidential", "confidentiality", "proprietary"));
        // 采购 -> procurement / vendor / purchasing
        CN_TO_EN_GLOSSARY.put("采购", List.of("procurement", "vendor", "purchasing"));
        // 供应商 -> vendor / supplier / procurement
        CN_TO_EN_GLOSSARY.put("供应商", List.of("vendor", "supplier", "procurement"));
        // 反骚扰 -> harassment / discrimination
        CN_TO_EN_GLOSSARY.put("反骚扰", List.of("harassment", "discrimination"));
        // 骚扰 -> harassment / discrimination
        CN_TO_EN_GLOSSARY.put("骚扰", List.of("harassment", "discrimination"));
        // 兼职 -> moonlighting / outside employment
        CN_TO_EN_GLOSSARY.put("兼职", List.of("moonlighting", "outside employment"));
        // 退货 -> return / returns / refund
        CN_TO_EN_GLOSSARY.put("退货", List.of("return", "returns", "refund"));
        // 退款 -> refund / billing
        CN_TO_EN_GLOSSARY.put("退款", List.of("refund", "billing"));
        // 保修 -> warranty / repair
        CN_TO_EN_GLOSSARY.put("保修", List.of("warranty", "repair"));
    }

    // 扫描用户问题里命中的中文制度词，翻译出一份不重复的英文补充关键词清单
    public List<String> expandEnglishAliases(String query) {
        // 空问题直接返回空列表
        if (query == null || query.isBlank()) {
            // 返回空列表
            return List.of();
        }
        // 转成小写用来检查原问题里是不是已经自己写了某个英文词
        String lower = query.toLowerCase(Locale.ROOT);
        // 用有序集合收集去重后的英文别名
        LinkedHashSet<String> aliases = new LinkedHashSet<>();
        // 挨个对照双语词典检查问题里是否出现对应中文词
        for (Map.Entry<String, List<String>> entry : CN_TO_EN_GLOSSARY.entrySet()) {
            // 只要原问题包含这个中文关键词就展开它的英文搭档
            if (query.contains(entry.getKey())) {
                // 把该中文词对应的每个英文别名逐一检查
                for (String en : entry.getValue()) {
                    // 原句里还没有这个英文词时才补进去，避免重复凑数
                    if (!lower.contains(en)) {
                        // 收进英文扩展词集合
                        aliases.add(en);
                    }
                }
            }
        }
        // 转成普通列表返回给检索引擎使用
        return new ArrayList<>(aliases);
    }

    // 把原始问题和刚刚翻译出的英文补充词拼成一句“双语增强提问”，用来算更准的查询向量
    public String buildExpandedEmbeddingText(String originalQuery, List<String> aliases) {
        // 如果没有需要补充的英文词，直接原样返回用户问题
        if (aliases == null || aliases.isEmpty()) {
            // 返回原句
            return originalQuery;
        }
        // 用空格把英文关键词缀在原问题后面
        return originalQuery + " " + String.join(" ", aliases);
    }
}