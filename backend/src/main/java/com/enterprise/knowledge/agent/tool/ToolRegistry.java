package com.enterprise.knowledge.agent.tool;

import com.enterprise.knowledge.agent.dto.AgentDtos.ToolDefinitionDto;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools = new LinkedHashMap<>();

    public ToolRegistry(List<AgentTool> registeredTools) {
        for (AgentTool tool : registeredTools) {
            tools.put(tool.name(), tool);
        }
    }

    public AgentTool getRequired(String name) {
        AgentTool tool = tools.get(name);
        if (tool == null) {
            throw DomainExceptions.badRequest("TOOL_VALIDATION_ERROR", "Unknown tool: " + name);
        }
        return tool;
    }

    public Optional<AgentTool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public List<ToolDefinitionDto> listDefinitions() {
        return tools.values().stream()
                .map(t -> new ToolDefinitionDto(t.name(), t.description(), t.sensitive(), t.inputSchema(), t.outputSchema()))
                .toList();
    }
}
