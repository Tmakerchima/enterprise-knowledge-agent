package com.enterprise.knowledge.agent.tool;

import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Deterministic enterprise travel lodging & meal budget calculator aligned with
 * 星辰智联科技有限公司差旅管理与报销制度 (02-travel-reimbursement-policy.md).
 */
@Component
public class ReimbursementCalculatorTool implements AgentTool {

    @Override
    public String name() {
        return "reimbursement_calculator";
    }

    @Override
    public String description() {
        return "Calculates deterministic enterprise travel accommodation and daily meal reimbursement limits by city tier, nights, days, and role level.";
    }

    @Override
    public boolean sensitive() {
        return false;
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("cityTier", Map.of("type", "string", "enum", List.of("TIER_1", "NEW_TIER_1", "OTHER")));
        props.put("nights", Map.of("type", "integer", "minimum", 1, "maximum", 60));
        props.put("days", Map.of("type", "integer", "minimum", 1, "maximum", 61));
        props.put("roleLevel", Map.of("type", "string", "enum", List.of("STANDARD", "EXECUTIVE")));
        return Map.of(
                "type", "object",
                "required", List.of("cityTier", "nights"),
                "additionalProperties", false,
                "properties", props
        );
    }

    @Override
    public Map<String, Object> outputSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "hotelRatePerNightCny", Map.of("type", "integer"),
                        "hotelTotalCny", Map.of("type", "integer"),
                        "mealRatePerDayCny", Map.of("type", "integer"),
                        "mealTotalCny", Map.of("type", "integer"),
                        "grandTotalCny", Map.of("type", "integer")
                )
        );
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String cityTier = (String) arguments.get("cityTier");
        int nights = ((Number) arguments.get("nights")).intValue();
        int days = arguments.containsKey("days") && arguments.get("days") != null
                ? ((Number) arguments.get("days")).intValue()
                : nights;
        String roleLevel = arguments.containsKey("roleLevel") && arguments.get("roleLevel") != null
                ? (String) arguments.get("roleLevel")
                : "STANDARD";

        int baseHotelRate = switch (cityTier) {
            case "TIER_1" -> 650;
            case "NEW_TIER_1" -> 480;
            default -> 350;
        };
        boolean isExecutive = "EXECUTIVE".equals(roleLevel);
        int effectiveHotelRate = isExecutive ? (int) Math.round(baseHotelRate * 1.3) : baseHotelRate;
        int mealRatePerDay = "TIER_1".equals(cityTier) ? 120 : 90;

        int hotelTotal = effectiveHotelRate * nights;
        int mealTotal = mealRatePerDay * days;
        int grandTotal = hotelTotal + mealTotal;

        String tierLabel = switch (cityTier) {
            case "TIER_1" -> "一线城市（北上广深）";
            case "NEW_TIER_1" -> "新一线/省会城市";
            default -> "其他城市";
        };
        String roleLabel = isExecutive ? "高管/总监级（上浮30%）" : "普通员工标准";

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cityTier", cityTier);
        result.put("roleLevel", roleLevel);
        result.put("nights", nights);
        result.put("days", days);
        result.put("hotelRatePerNightCny", effectiveHotelRate);
        result.put("hotelTotalCny", hotelTotal);
        result.put("mealRatePerDayCny", mealRatePerDay);
        result.put("mealTotalCny", mealTotal);
        result.put("grandTotalCny", grandTotal);

        String summary = String.format("""
                根据《差旅管理与报销制度》及 `reimbursement_calculator` 计算结果：
                - **城市等级**：%s
                - **职级标准**：%s
                - **住宿费上限**：%d 元/晚 × %d 晚 = **%d 元**
                - **伙食补助（餐补）**：%d 元/天 × %d 天 = **%d 元**
                - **合计可报销预算上限**：**%d 元**（不含机票/高铁等城际交通费；出差结束后须在 15 天内凭合规发票提交报销）""",
                tierLabel, roleLabel, effectiveHotelRate, nights, hotelTotal,
                mealRatePerDay, days, mealTotal, grandTotal);

        return new ToolExecutionResult(true, result, summary);
    }
}
