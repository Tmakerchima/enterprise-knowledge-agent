package com.enterprise.knowledge.agent.tool;

import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.rag.HybridRetrievalService;
import com.enterprise.knowledge.rag.HybridRetrievalService.RetrievalOutcome;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RagSearchTool implements AgentTool {

    private final HybridRetrievalService retrievalService;

    public RagSearchTool(HybridRetrievalService retrievalService) {
        this.retrievalService = retrievalService;
    }

    @Override
    public String name() {
        return "rag_search";
    }

    @Override
    public String description() {
        return "Hybrid enterprise knowledge base retrieval enforcing strict workspace isolation and RBAC access control.";
    }

    @Override
    public boolean sensitive() {
        return false;
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("query", Map.of("type", "string", "minLength", 1, "maxLength", 1000));
        props.put("mode", Map.of("type", "string", "enum", List.of("HYBRID", "VECTOR", "KEYWORD")));
        props.put("topK", Map.of("type", "integer", "minimum", 1, "maximum", 20));
        props.put("category", Map.of("type", "string", "maxLength", 100));
        return Map.of(
                "type", "object",
                "required", List.of("query"),
                "additionalProperties", false,
                "properties", props
        );
    }

    @Override
    public Map<String, Object> outputSchema() {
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

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String query = (String) arguments.get("query");
        RetrievalMode mode = arguments.containsKey("mode")
                ? RetrievalMode.valueOf((String) arguments.get("mode"))
                : (context.retrievalMode() != null ? context.retrievalMode() : RetrievalMode.HYBRID);
        int topK = arguments.containsKey("topK")
                ? ((Number) arguments.get("topK")).intValue()
                : context.topK();
        String category = (String) arguments.get("category");

        RetrievalOutcome outcome = retrievalService.retrieve(
                context.principal(), query, mode, topK, category, null, context.conversationId(),
                context.targetWorkspaceId(), true);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("grounded", outcome.grounded());
        data.put("topScore", outcome.topScore());
        data.put("totalHits", outcome.searchResponse().totalHits());
        data.put("results", outcome.searchResponse().results());
        data.put("citations", outcome.citations());

        String summary = "Retrieved " + outcome.searchResponse().totalHits()
                + " chunk(s), topScore=" + outcome.topScore()
                + ", grounded=" + outcome.grounded();
        return new ToolExecutionResult(true, data, summary);
    }
}
