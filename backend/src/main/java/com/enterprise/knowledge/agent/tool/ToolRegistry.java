package com.enterprise.knowledge.agent.tool;

// 引入工具说明书 DTO、领域异常以及 Spring 组件注解
import com.enterprise.knowledge.agent.dto.AgentDtos.ToolDefinitionDto;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import org.springframework.stereotype.Component;

import java.util.*;

// 智能体工具箱总管：启动时自动把所有实现 AgentTool 的工具收进来按名字排好，随用随取
@Component
public class ToolRegistry {

    // 用有序字典按“工具名 -> 工具实例”存好所有注册进来的工具
    private final Map<String, AgentTool> tools = new LinkedHashMap<>();

    // 构造函数：Spring 自动把项目里所有 AgentTool 组件打包传进来逐个登记入库
    public ToolRegistry(List<AgentTool> registeredTools) {
        // 把每一把工具按它的唯一名字挂到工具架上
        for (AgentTool tool : registeredTools) {
            // 按工具名登记
            tools.put(tool.name(), tool);
        }
    }

    // 按名字取出必须存在的工具：找不到就立刻报 400 工具校验错
    public AgentTool getRequired(String name) {
        // 从工具架里按名字查找
        AgentTool tool = tools.get(name);
        // 找不到这把工具就直接拦下报错
        if (tool == null) {
            // 抛出未知工具异常
            throw DomainExceptions.badRequest("TOOL_VALIDATION_ERROR", "Unknown tool: " + name);
        }
        // 返回找到的工具实例
        return tool;
    }

    // 温柔查找工具：有就包在 Optional 里，没有就返回空不抛错
    public Optional<AgentTool> find(String name) {
        // 用 Optional 包装查找结果
        return Optional.ofNullable(tools.get(name));
    }

    // 把工具箱里每把工具的公开说明书整理成列表，方便前端或调试接口展示
    public List<ToolDefinitionDto> listDefinitions() {
        // 遍历全部工具并提取名称、描述、敏感标记和输入输出 Schema
        return tools.values().stream()
                .map(t -> new ToolDefinitionDto(t.name(), t.description(), t.sensitive(), t.inputSchema(), t.outputSchema()))
                .toList();
    }
}