package com.enterprise.knowledge.agent.tool;

// 引入 Spring 组件注解和常用集合工具类
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Deterministic enterprise travel lodging & meal budget calculator aligned with
 * 星辰智联科技有限公司差旅管理与报销制度 (02-travel-reimbursement-policy.md).
 */
// 精准差旅报销计算器工具（reimbursement_calculator）：严格按公司差旅制度算住宿和餐补上限，绝不靠大模型心算出错
@Component
public class ReimbursementCalculatorTool implements AgentTool {

    // 工具代号名：reimbursement_calculator
    @Override
    public String name() {
        // 返回计算器工具名
        return "reimbursement_calculator";
    }

    // 工具用途说明
    @Override
    public String description() {
        // 说明按城市等级、晚数、天数和职级精准计算企业出差住宿和伙食预算上限
        return "Calculates deterministic enterprise travel accommodation and daily meal reimbursement limits by city tier, nights, days, and role level.";
    }

    // 纯数学计算不会对外修改任何东西，不属于敏感工具
    @Override
    public boolean sensitive() {
        // 返回非敏感标记
        return false;
    }

    // 定义计算器输入参数体检表：cityTier 和 nights 必填，days/roleLevel 选填，数值范围严格封顶
    @Override
    public Map<String, Object> inputSchema() {
        // 逐项声明合法参数格式
        Map<String, Object> props = new LinkedHashMap<>();
        // 城市级别：只能选一线 TIER_1、新一线 NEW_TIER_1 或其他 OTHER
        props.put("cityTier", Map.of("type", "string", "enum", List.of("TIER_1", "NEW_TIER_1", "OTHER")));
        // 住宿晚数：1 到 60 晚之间的整数
        props.put("nights", Map.of("type", "integer", "minimum", 1, "maximum", 60));
        // 出差天数：1 到 61 天之间的整数
        props.put("days", Map.of("type", "integer", "minimum", 1, "maximum", 61));
        // 员工职级：普通员工 STANDARD 或高管总监 EXECUTIVE
        props.put("roleLevel", Map.of("type", "string", "enum", List.of("STANDARD", "EXECUTIVE")));
        // 返回完整 JSON Schema
        return Map.of(
                "type", "object",
                "required", List.of("cityTier", "nights"),
                "additionalProperties", false,
                "properties", props
        );
    }

    // 定义计算器输出结构说明书：清楚列出住宿单价/小计、餐补单价/小计和总预算五个金额字段
    @Override
    public Map<String, Object> outputSchema() {
        // 声明输出金额字段类型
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

    // 核心计算逻辑：按制度表精准算出住宿费、餐补和合计预算，同时生成结构化账单和中文明细说明
    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        // 读取城市档位代码
        String cityTier = (String) arguments.get("cityTier");
        // 读取住宿晚数
        int nights = ((Number) arguments.get("nights")).intValue();
        // 读取出差天数（没单独传时默认和晚数一样）
        int days = arguments.containsKey("days") && arguments.get("days") != null
                ? ((Number) arguments.get("days")).intValue()
                : nights;
        // 读取职级（没传时默认普通员工 STANDARD）
        String roleLevel = arguments.containsKey("roleLevel") && arguments.get("roleLevel") != null
                ? (String) arguments.get("roleLevel")
                : "STANDARD";

        // 按城市级别查出普通员工每晚住宿基础上限：一线 650、新一线 480、其他 350
        int baseHotelRate = switch (cityTier) {
            case "TIER_1" -> 650;
            case "NEW_TIER_1" -> 480;
            default -> 350;
        };
        // 判断是不是高管/总监级
        boolean isExecutive = "EXECUTIVE".equals(roleLevel);
        // 高管住宿标准按制度上浮 30%（四舍五入取整）
        int effectiveHotelRate = isExecutive ? (int) Math.round(baseHotelRate * 1.3) : baseHotelRate;
        // 按城市级别查出每日伙食补助：一线 120 元/天，其他地区 90 元/天
        int mealRatePerDay = "TIER_1".equals(cityTier) ? 120 : 90;

        // 算住宿费小计 = 每晚标准 × 晚数
        int hotelTotal = effectiveHotelRate * nights;
        // 算伙食补助小计 = 每天餐补 × 天数
        int mealTotal = mealRatePerDay * days;
        // 算合计可报销预算上限
        int grandTotal = hotelTotal + mealTotal;

        // 把城市档位代码翻译成好懂的中文名称
        String tierLabel = switch (cityTier) {
            case "TIER_1" -> "一线城市（北上广深）";
            case "NEW_TIER_1" -> "新一线/省会城市";
            default -> "其他城市";
        };
        // 把职级代码翻译成中文标签
        String roleLabel = isExecutive ? "高管/总监级（上浮30%）" : "普通员工标准";

        // 组装结构化数字结果字典，方便前端或日志精准读取
        Map<String, Object> result = new LinkedHashMap<>();
        // 写入城市档位
        result.put("cityTier", cityTier);
        // 写入职级档位
        result.put("roleLevel", roleLevel);
        // 写入住宿晚数
        result.put("nights", nights);
        // 写入出差天数
        result.put("days", days);
        // 写入每晚住宿上限（元）
        result.put("hotelRatePerNightCny", effectiveHotelRate);
        // 写入住宿小计（元）
        result.put("hotelTotalCny", hotelTotal);
        // 写入每日餐补标准（元）
        result.put("mealRatePerDayCny", mealRatePerDay);
        // 写入餐补小计（元）
        result.put("mealTotalCny", mealTotal);
        // 写入合计总预算（元）
        result.put("grandTotalCny", grandTotal);

        // 把算好的各项费用套进清晰整齐的 Markdown 账单模板里
        String summary = String.format("""
                根据《差旅管理与报销制度》及 `reimbursement_calculator` 计算结果：
                - **城市等级**：%s
                - **职级标准**：%s
                - **住宿费上限**：%d 元/晚 × %d 晚 = **%d 元**
                - **伙食补助（餐补）**：%d 元/天 × %d 天 = **%d 元**
                - **合计可报销预算上限**：**%d 元**（不含机票/高铁等城际交通费；出差结束后须在 15 天内凭合规发票提交报销）""",
                tierLabel, roleLabel, effectiveHotelRate, nights, hotelTotal,
                mealRatePerDay, days, mealTotal, grandTotal);

        // 返回成功结果与完整费用明细
        return new ToolExecutionResult(true, result, summary);
    }
}