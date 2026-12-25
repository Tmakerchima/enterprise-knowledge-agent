package com.enterprise.knowledge.agent.tool;

import com.enterprise.knowledge.common.exception.ToolValidationException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Validates tool call arguments against each tool's explicit JSON Schema BEFORE execution.
 * Enforces required fields, primitive types, enums, min/max numeric ranges, string length,
 * and rejects unknown properties when additionalProperties=false.
 */
@Component
public class ToolArgumentValidator {

    @SuppressWarnings("unchecked")
    public void validate(AgentTool tool, Map<String, Object> arguments) {
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        Map<String, String> errors = new LinkedHashMap<>();

        List<String> required = (List<String>) schema.getOrDefault("required", List.of());
        for (String reqField : required) {
            if (!args.containsKey(reqField) || args.get(reqField) == null
                    || (args.get(reqField) instanceof String s && s.isBlank())) {
                errors.put(reqField, "is required");
            }
        }

        Map<String, Map<String, Object>> properties =
                (Map<String, Map<String, Object>>) schema.getOrDefault("properties", Map.of());
        boolean allowAdditional = !Boolean.FALSE.equals(schema.get("additionalProperties"));

        for (Map.Entry<String, Object> entry : args.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (!properties.containsKey(key)) {
                if (!allowAdditional) {
                    errors.put(key, "is not an allowed parameter");
                }
                continue;
            }
            if (val == null) {
                continue;
            }
            Map<String, Object> propSchema = properties.get(key);
            validateProperty(key, val, propSchema, errors);
        }

        if (!errors.isEmpty()) {
            throw new ToolValidationException(
                    tool.name(),
                    "Invalid tool arguments for " + tool.name() + ": " + errors,
                    errors
            );
        }
    }

    @SuppressWarnings("unchecked")
    private void validateProperty(String field, Object val, Map<String, Object> propSchema, Map<String, String> errors) {
        String expectedType = (String) propSchema.get("type");
        if (expectedType != null) {
            switch (expectedType) {
                case "string" -> {
                    if (!(val instanceof String str)) {
                        errors.put(field, "must be a string");
                        return;
                    }
                    Integer minLen = asInt(propSchema.get("minLength"));
                    Integer maxLen = asInt(propSchema.get("maxLength"));
                    if (minLen != null && str.trim().length() < minLen) {
                        errors.put(field, "must be at least " + minLen + " characters");
                    }
                    if (maxLen != null && str.length() > maxLen) {
                        errors.put(field, "must be at most " + maxLen + " characters");
                    }
                    List<String> enumValues = (List<String>) propSchema.get("enum");
                    if (enumValues != null && !enumValues.contains(str)) {
                        errors.put(field, "must be one of " + enumValues);
                    }
                }
                case "integer" -> {
                    if (!(val instanceof Integer || val instanceof Long)) {
                        errors.put(field, "must be an integer");
                        return;
                    }
                    long num = ((Number) val).longValue();
                    Number min = (Number) propSchema.get("minimum");
                    Number max = (Number) propSchema.get("maximum");
                    if (min != null && max != null && (num < min.longValue() || num > max.longValue())) {
                        errors.put(field, "must be between " + min.longValue() + " and " + max.longValue());
                    } else if (min != null && num < min.longValue()) {
                        errors.put(field, "must be >= " + min.longValue());
                    } else if (max != null && num > max.longValue()) {
                        errors.put(field, "must be <= " + max.longValue());
                    }
                }
                case "number" -> {
                    if (!(val instanceof Number num)) {
                        errors.put(field, "must be a number");
                        return;
                    }
                    double d = num.doubleValue();
                    Number min = (Number) propSchema.get("minimum");
                    Number max = (Number) propSchema.get("maximum");
                    if (min != null && d < min.doubleValue()) {
                        errors.put(field, "must be >= " + min);
                    }
                    if (max != null && d > max.doubleValue()) {
                        errors.put(field, "must be <= " + max);
                    }
                }
                case "boolean" -> {
                    if (!(val instanceof Boolean)) {
                        errors.put(field, "must be a boolean");
                    }
                }
                default -> {
                    // object / array passthrough
                }
            }
        }
    }

    private Integer asInt(Object o) {
        return o instanceof Number n ? n.intValue() : null;
    }
}
