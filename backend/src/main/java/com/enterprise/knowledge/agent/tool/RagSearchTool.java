package com.enterprise.knowledge.agent.tool;

// 引入检索模式枚举、混合检索服务、检索结果包以及 Spring 组件注解
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.rag.HybridRetrievalService;
import com.enterprise.knowledge.rag.HybridRetrievalService.RetrievalOutcome;
import org.springframework.stereotype.Component;

import java.util.*;

// 知识库检索工具（rag_search）：给智能体用来翻阅企业文档、查制度条文并带回编号引用的主打工具
@Component
public class RagSearchTool implements AgentTool {

    // 真正执行租户隔离、权限过滤与混合排序的检索引擎
    private final HybridRetrievalService retrievalService;

    // 构造函数：注入混合检索服务
    public RagSearchTool(HybridRetrievalService retrievalService) {
        // 保存混合检索服务引用
        this.retrievalService = retrievalService;
    }

    // 工具代号名：rag_search
    @Override
    public String name() {
        // 返回工具名
        return "rag_search";
    }

    // 工具用途说明
    @Override
    public String description() {
        // 说明这是一个带严格租户隔离与 RBAC 权限过滤的企业知识库混合检索工具
        return "Hybrid enterprise knowledge base retrieval enforcing strict workspace isolation and RBAC access control.";
    }

    // 只读查资料不会修改外部世界，不属于敏感工具，无需管理员审批
    @Override
    public boolean sensitive() {
        // 返回非敏感标记
        return false;
    }

    // 定义 rag_search 的输入参数体检表：query 必填，mode/topK/category 选填，且拒绝陌生多余参数
    @Override
    public Map<String, Object> inputSchema() {
        // 逐个声明合法字段的格式规则
        Map<String, Object> props = new LinkedHashMap<>();
        // 搜索问题：1 到 1000 字字符串
        props.put("query", Map.of("type", "string", "minLength", 1, "maxLength", 1000));
        // 检索模式：只能选 HYBRID、VECTOR 或 KEYWORD
        props.put("mode", Map.of("type", "string", "enum", List.of("HYBRID", "VECTOR", "KEYWORD")));
        // 返回条数上限：1 到 20 之间的整数
        props.put("topK", Map.of("type", "integer", "minimum", 1, "maximum", 20));
        // 分类筛选：最长 100 字字符串
        props.put("category", Map.of("type", "string", "maxLength", 100));
        // 组装完整的 JSON Schema 对象返回
        return Map.of(
                "type", "object",
                "required", List.of("query"),
                "additionalProperties", false,
                "properties", props
        );
    }

    // 定义 rag_search 的输出结构说明书
    @Override
    public Map<String, Object> outputSchema() {
        // 声明会返回是否有据、最高分、命中数和引用列表四个关键字段
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "grounded", Map.of("type", "boolean"),
                        "topScore", Map.of("type", "number"),
                        "totalHits", Map.of("type", "integer"),
                        "citations", Map.of("type", "array")
                )
        );
    }

    // 执行知识检索：提取参数 -> 带着当前用户身份调用混合检索引擎 -> 把命中片段和引用卡片打包交回
    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        // 取出搜索问题文本
        String query = (String) arguments.get("query");
        // 优先用参数里指定的检索模式，否则沿用上下文里的默认模式
        RetrievalMode mode = arguments.containsKey("mode")
                ? RetrievalMode.valueOf((String) arguments.get("mode"))
                : (context.retrievalMode() != null ? context.retrievalMode() : RetrievalMode.HYBRID);
        // 优先用参数里的 topK，否则沿用上下文的 topK
        int topK = arguments.containsKey("topK")
                ? ((Number) arguments.get("topK")).intValue()
                : context.topK();
        // 取出可选的分类过滤词
        String category = (String) arguments.get("category");

        // 带着当前登录用户身份和目标租户范围跑一次完整混合检索并记录审计日志
        RetrievalOutcome outcome = retrievalService.retrieve(
                context.principal(), query, mode, topK, category, null, context.conversationId(),
                context.targetWorkspaceId(), true);

        // 把检索结果整理进结构化输出字典供后续合成步骤使用
        Map<String, Object> data = new LinkedHashMap<>();
        // 写入是否有足够依据
        data.put("grounded", outcome.grounded());
        // 写入第一名最高得分
        data.put("topScore", outcome.topScore());
        // 写入命中条数
        data.put("totalHits", outcome.searchResponse().totalHits());
        // 写入完整切片列表
        data.put("results", outcome.searchResponse().results());
        // 写入 [1][2] 引用卡片列表
        data.put("citations", outcome.citations());

        // 拼一句给步骤轨迹日志看的简明总结
        String summary = "Retrieved " + outcome.searchResponse().totalHits()
                + " chunk(s), topScore=" + outcome.topScore()
                + ", grounded=" + outcome.grounded();
        // 返回工具执行成功结果
        return new ToolExecutionResult(true, data, summary);
    }
}