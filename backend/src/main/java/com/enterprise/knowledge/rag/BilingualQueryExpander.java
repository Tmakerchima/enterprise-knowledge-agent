package com.enterprise.knowledge.rag;

import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Lightweight CN->EN enterprise domain glossary expander used at query time so Chinese
 * questions accurately retrieve official English policy clauses (e.g., Apple Business Conduct,
 * GitLab Handbook, Google Code of Conduct, Basecamp Handbook, Netflix Culture Memo)
 * under both local-test and multilingual vector/BM25 retrieval.
 */
@Component
public class BilingualQueryExpander {

    private static final Map<String, List<String>> CN_TO_EN_GLOSSARY = new LinkedHashMap<>();

    static {
        CN_TO_EN_GLOSSARY.put("利益冲突", List.of("conflict", "conflicts", "interest"));
        CN_TO_EN_GLOSSARY.put("礼品", List.of("gift", "gifts", "entertainment", "hospitality"));
        CN_TO_EN_GLOSSARY.put("礼物", List.of("gift", "gifts"));
        CN_TO_EN_GLOSSARY.put("馈赠", List.of("gift", "gifts", "hospitality"));
        CN_TO_EN_GLOSSARY.put("招待", List.of("entertainment", "meals", "hospitality"));
        CN_TO_EN_GLOSSARY.put("反贿赂", List.of("bribery", "corruption", "anti-corruption"));
        CN_TO_EN_GLOSSARY.put("贿赂", List.of("bribery", "corruption"));
        CN_TO_EN_GLOSSARY.put("商业行为", List.of("business", "conduct", "ethics"));
        CN_TO_EN_GLOSSARY.put("行为准则", List.of("conduct", "ethics", "compliance"));
        CN_TO_EN_GLOSSARY.put("远程办公", List.of("remote", "all-remote", "asynchronous"));
        CN_TO_EN_GLOSSARY.put("远程", List.of("remote", "all-remote"));
        CN_TO_EN_GLOSSARY.put("差旅", List.of("travel", "expense", "expenses", "lodging", "hotel"));
        CN_TO_EN_GLOSSARY.put("出差", List.of("travel", "expense", "hotel"));
        CN_TO_EN_GLOSSARY.put("报销", List.of("expense", "expenses", "reimbursement", "receipt"));
        CN_TO_EN_GLOSSARY.put("年假", List.of("vacation", "pto", "time off", "leave"));
        CN_TO_EN_GLOSSARY.put("带薪休假", List.of("pto", "paid time off", "vacation", "leave"));
        CN_TO_EN_GLOSSARY.put("休假", List.of("vacation", "leave", "pto", "time off"));
        CN_TO_EN_GLOSSARY.put("假期", List.of("vacation", "leave", "holiday", "pto"));
        CN_TO_EN_GLOSSARY.put("育儿假", List.of("parental", "maternity", "paternity", "leave"));
        CN_TO_EN_GLOSSARY.put("病假", List.of("sick", "medical", "leave"));
        CN_TO_EN_GLOSSARY.put("福利", List.of("benefits", "perks"));
        CN_TO_EN_GLOSSARY.put("薪酬", List.of("compensation", "salary", "pay"));
        CN_TO_EN_GLOSSARY.put("入职", List.of("onboarding", "getting started"));
        CN_TO_EN_GLOSSARY.put("绩效", List.of("performance", "feedback", "review"));
        CN_TO_EN_GLOSSARY.put("企业文化", List.of("culture", "values", "principles"));
        CN_TO_EN_GLOSSARY.put("价值观", List.of("values", "principles", "culture"));
        CN_TO_EN_GLOSSARY.put("领导力准则", List.of("leadership", "principles"));
        CN_TO_EN_GLOSSARY.put("信息安全", List.of("security", "zero trust", "access"));
        CN_TO_EN_GLOSSARY.put("零信任", List.of("zero trust", "security"));
        CN_TO_EN_GLOSSARY.put("密码", List.of("password", "authentication", "security"));
        CN_TO_EN_GLOSSARY.put("故障", List.of("incident", "outage", "escalation"));
        CN_TO_EN_GLOSSARY.put("事故", List.of("incident", "response", "postmortem"));
        CN_TO_EN_GLOSSARY.put("代码评审", List.of("code review", "review", "cl"));
        CN_TO_EN_GLOSSARY.put("代码审查", List.of("code review", "review"));
        CN_TO_EN_GLOSSARY.put("保密", List.of("confidential", "confidentiality", "proprietary"));
        CN_TO_EN_GLOSSARY.put("采购", List.of("procurement", "vendor", "purchasing"));
        CN_TO_EN_GLOSSARY.put("供应商", List.of("vendor", "supplier", "procurement"));
        CN_TO_EN_GLOSSARY.put("反骚扰", List.of("harassment", "discrimination"));
        CN_TO_EN_GLOSSARY.put("骚扰", List.of("harassment", "discrimination"));
        CN_TO_EN_GLOSSARY.put("兼职", List.of("moonlighting", "outside employment"));
        CN_TO_EN_GLOSSARY.put("退货", List.of("return", "returns", "refund"));
        CN_TO_EN_GLOSSARY.put("退款", List.of("refund", "billing"));
        CN_TO_EN_GLOSSARY.put("保修", List.of("warranty", "repair"));
    }

    public List<String> expandEnglishAliases(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String lower = query.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> aliases = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> entry : CN_TO_EN_GLOSSARY.entrySet()) {
            if (query.contains(entry.getKey())) {
                for (String en : entry.getValue()) {
                    if (!lower.contains(en)) {
                        aliases.add(en);
                    }
                }
            }
        }
        return new ArrayList<>(aliases);
    }

    public String buildExpandedEmbeddingText(String originalQuery, List<String> aliases) {
        if (aliases == null || aliases.isEmpty()) {
            return originalQuery;
        }
        return originalQuery + " " + String.join(" ", aliases);
    }
}
