package com.enterprise.knowledge.agent.tool;

import com.enterprise.knowledge.document.DocumentService;
import com.enterprise.knowledge.document.dto.DocumentDtos.DocumentResponse;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DocumentCatalogTool implements AgentTool {

    private final DocumentService documentService;

    public DocumentCatalogTool(DocumentService documentService) {
        this.documentService = documentService;
    }

    @Override
    public String name() {
        return "document_catalog";
    }

    @Override
    public String description() {
        return "Lists accessible enterprise knowledge documents in the user's workspace according to their RBAC permissions.";
    }

    @Override
    public boolean sensitive() {
        return false;
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("category", Map.of("type", "string", "maxLength", 100));
        props.put("query", Map.of("type", "string", "maxLength", 200));
        return Map.of(
                "type", "object",
                "required", List.of(),
                "additionalProperties", false,
                "properties", props
        );
    }

    @Override
    public Map<String, Object> outputSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "count", Map.of("type", "integer"),
                        "documents", Map.of("type", "array")
                )
        );
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String category = (String) arguments.get("category");
        String query = (String) arguments.get("query");
        List<DocumentResponse> docs = documentService.listDocuments(
                context.principal(), null, category, null, query, context.targetWorkspaceId());

        StringBuilder sb = new StringBuilder();
        sb.append("当前您有权访问的企业知识库文档共有 **").append(docs.size()).append(" 份**：\n\n");
        for (int i = 0; i < docs.size(); i++) {
            DocumentResponse d = docs.get(i);
            sb.append(i + 1).append(". **").append(d.title()).append("** (`").append(d.fileName()).append("`)");
            if (d.workspaceName() != null && !d.workspaceName().isBlank()) {
                sb.append(" — 租户：`").append(d.workspaceName()).append("`");
            }
            sb.append(" — 权限：`").append(d.accessLevel()).append("`，分类：`").append(d.category())
                    .append("`，状态：`").append(d.status()).append("`，分块数：").append(d.chunkCount()).append("\n");
        }

        List<Map<String, Object>> compactDocs = docs.stream()
                .map(d -> Map.<String, Object>of(
                        "id", d.id().toString(),
                        "title", d.title(),
                        "fileName", d.fileName(),
                        "accessLevel", d.accessLevel().name(),
                        "category", d.category(),
                        "status", d.status().name(),
                        "chunkCount", d.chunkCount()
                ))
                .toList();

        return new ToolExecutionResult(
                true,
                Map.of("count", docs.size(), "documents", compactDocs),
                sb.toString().trim()
        );
    }
}
