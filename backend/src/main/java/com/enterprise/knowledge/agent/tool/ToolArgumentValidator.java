package com.enterprise.knowledge.agent.tool;

// 引入工具参数校验异常、Spring 组件注解和集合工具类
import com.enterprise.knowledge.common.exception.ToolValidationException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Validates tool call arguments against each tool's explicit JSON Schema BEFORE execution.
 * Enforces required fields, primitive types, enums, min/max numeric ranges, string length,
 * and rejects unknown properties when additionalProperties=false.
 */
// 工具参数安检员：在任何工具真正动手干活之前，拿着它的 JSON Schema 体检表逐项查参数，不合格立刻拒执行！
@Component
public class ToolArgumentValidator {

    // 核对本次传入的参数包是否完全符合目标工具的 inputSchema 规则，有毛病就汇总所有错误一口气报出
    @SuppressWarnings("unchecked")
    public void validate(AgentTool tool, Map<String, Object> arguments) {
        // 取出这把工具公布的输入参数规则表
        Map<String, Object> schema = tool.inputSchema();
        // 防御空参数包：传 null 时当空字典处理
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        // 用来收集“哪个字段犯了什么错”的错题本
        Map<String, String> errors = new LinkedHashMap<>();

        // 第一关：检查所有必填字段（required）有没有漏填或填成纯空格
        List<String> required = (List<String>) schema.getOrDefault("required", List.of());
        // 挨个核对每个必填项
        for (String reqField : required) {
            // 缺键、值为 null，或者字符串是纯空白都算漏填
            if (!args.containsKey(reqField) || args.get(reqField) == null
                    || (args.get(reqField) instanceof String s && s.isBlank())) {
                // 记入错题本：此项必填
                errors.put(reqField, "is required");
            }
        }

        // 第二关：取出每个允许字段的详细规则，并检查是否禁止乱塞“表外多余字段”
        Map<String, Map<String, Object>> properties =
                (Map<String, Map<String, Object>>) schema.getOrDefault("properties", Map.of());
        // 如果规则明确写了 additionalProperties=false，就不允许传规则里没定义的陌生参数
        boolean allowAdditional = !Boolean.FALSE.equals(schema.get("additionalProperties"));

        // 逐项检查调用方传进来的每一个参数
        for (Map.Entry<String, Object> entry : args.entrySet()) {
            // 取出参数名
            String key = entry.getKey();
            // 取出参数值
            Object val = entry.getValue();
            // 如果这个参数名不在工具说明书的属性列表里
            if (!properties.containsKey(key)) {
                // 禁止额外字段时直接判违规
                if (!allowAdditional) {
                    // 记入错题本：不允许的陌生参数
                    errors.put(key, "is not an allowed parameter");
                }
                // 跳过后续类型检查
                continue;
            }
            // 可选字段传了 null 就跳过细项检查（必填项前面第一关已经拦过了）
            if (val == null) {
                // 继续看下一个字段
                continue;
            }
            // 取出该字段的详细体检规则并校验类型和取值范围
            Map<String, Object> propSchema = properties.get(key);
            // 执行单字段精细校验
            validateProperty(key, val, propSchema, errors);
        }

        // 只要错题本里记了任何一条错误，立刻抛出 ToolValidationException 拦在工具执行门外
        if (!errors.isEmpty()) {
            // 带着工具名、可读汇总和逐字段错误明细抛出异常
            throw new ToolValidationException(
                    tool.name(),
                    "Invalid tool arguments for " + tool.name() + ": " + errors,
                    errors
            );
        }
    }

    // 针对单个字段检查数据类型（string / integer / number / boolean）、字数长度、枚举白名单和数字上下限
    @SuppressWarnings("unchecked")
    private void validateProperty(String field, Object val, Map<String, Object> propSchema, Map<String, String> errors) {
        // 读取规则要求的数据类型
        String expectedType = (String) propSchema.get("type");
        // 规则标明了类型时按不同分支逐项检验
        if (expectedType != null) {
            // 根据期望类型分流校验
            switch (expectedType) {
                // 字符串类型检查：必须是 String，且满足最小/最大长度和枚举白名单
                case "string" -> {
                    // 不是字符串立刻登记错误并返回
                    if (!(val instanceof String str)) {
                        // 记错：必须是字符串
                        errors.put(field, "must be a string");
                        // 结束该字段校验
                        return;
                    }
                    // 读取最小长度要求
                    Integer minLen = asInt(propSchema.get("minLength"));
                    // 读取最大长度要求
                    Integer maxLen = asInt(propSchema.get("maxLength"));
                    // 检查去空格后是否太短
                    if (minLen != null && str.trim().length() < minLen) {
                        // 记错：字数不够
                        errors.put(field, "must be at least " + minLen + " characters");
                    }
                    // 检查是否超过最大字数限制
                    if (maxLen != null && str.length() > maxLen) {
                        // 记错：字数超标
                        errors.put(field, "must be at most " + maxLen + " characters");
                    }
                    // 读取允许取值的枚举选项清单
                    List<String> enumValues = (List<String>) propSchema.get("enum");
                    // 规定了枚举选项但传的值不在清单里就报错
                    if (enumValues != null && !enumValues.contains(str)) {
                        // 记错：不在允许的选项中
                        errors.put(field, "must be one of " + enumValues);
                    }
                }
                // 整数类型检查：必须是 Integer 或 Long，且落在 minimum ~ maximum 之间
                case "integer" -> {
                    // 不是整数类型立刻判错
                    if (!(val instanceof Integer || val instanceof Long)) {
                        // 记错：必须是整数
                        errors.put(field, "must be an integer");
                        // 结束该字段校验
                        return;
                    }
                    // 统一转成长整型比较大小
                    long num = ((Number) val).longValue();
                    // 读取允许的最小值
                    Number min = (Number) propSchema.get("minimum");
                    // 读取允许的最大值
                    Number max = (Number) propSchema.get("maximum");
                    // 同时有上下限时检查是否越出区间
                    if (min != null && max != null && (num < min.longValue() || num > max.longValue())) {
                        // 记错：不在允许区间内
                        errors.put(field, "must be between " + min.longValue() + " and " + max.longValue());
                    } else if (min != null && num < min.longValue()) {
                        // 记错：低于下限
                        errors.put(field, "must be >= " + min.longValue());
                    } else if (max != null && num > max.longValue()) {
                        // 记错：超出上限
                        errors.put(field, "must be <= " + max.longValue());
                    }
                }
                // 通用数字类型检查（含小数）：检查是否 Number 以及上下限
                case "number" -> {
                    // 不是数字类型立刻判错
                    if (!(val instanceof Number num)) {
                        // 记错：必须是数字
                        errors.put(field, "must be a number");
                        // 结束该字段校验
                        return;
                    }
                    // 转成双精度浮点数比较大小
                    double d = num.doubleValue();
                    // 读取最小值限制
                    Number min = (Number) propSchema.get("minimum");
                    // 读取最大值限制
                    Number max = (Number) propSchema.get("maximum");
                    // 小于下限时报错
                    if (min != null && d < min.doubleValue()) {
                        // 记错：低于最小值
                        errors.put(field, "must be >= " + min);
                    }
                    // 大于上限时报错
                    if (max != null && d > max.doubleValue()) {
                        // 记错：高于最大值
                        errors.put(field, "must be <= " + max);
                    }
                }
                // 布尔类型检查：只能是 true 或 false
                case "boolean" -> {
                    // 不是布尔值就登记错误
                    if (!(val instanceof Boolean)) {
                        // 记错：必须是布尔值
                        errors.put(field, "must be a boolean");
                    }
                }
                // 对象或数组等复合类型直接放行
                default -> {
                    // 复合类型不做额外基础校验
                }
            }
        }
    }

    // 安全把规则表里的数字配置转成 Integer（不是数字就返回 null）
    private Integer asInt(Object o) {
        // 是数字就取整，否则返回 null
        return o instanceof Number n ? n.intValue() : null;
    }
}