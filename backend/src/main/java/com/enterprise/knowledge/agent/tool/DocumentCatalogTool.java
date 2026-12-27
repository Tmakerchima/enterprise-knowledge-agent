package com.enterprise.knowledge.agent.tool;

// 引入文档管理服务、文档响应 DTO、Spring 组件注解和集合类
import com.enterprise.knowledge.document.DocumentService;
import com.enterprise.knowledge.document.dto.DocumentDtos.DocumentResponse;
import org.springframework.stereotype.Component;

import java.util.*;

// 知识库文档目录工具（document_catalog）：帮员工一眼列出“我当前有权看到哪些企业文档”
@Component
public class DocumentCatalogTool implements AgentTool {

    // 背后负责按租户和角色权限过滤文档列表的文档服务
    private final DocumentService documentService;

    // 构造函数：注入文档服务
    public DocumentCatalogTool(DocumentService documentService) {
        // 保存文档服务引用
        this.documentService = documentService;
    }

    // 工具代号名：document_catalog
    @Override
    public String name() {
        // 返回工具名
        return "document_catalog";
    }

    // 工具用途说明
    @Override
    public String description() {
        // 说明它用来按当前员工的 RBAC 权限列出可见的企业文档清单
        return "Lists accessible enterprise knowledge documents in the user's workspace according to their RBAC permissions.";
    }

    // 只读查看目录不会修改数据，不是敏感工具
    @Override
    public boolean sensitive() {
        // 返回非敏感标记
        return false;
    }

    // 定义输入参数规则：category 和 query 都是选填，不允许传入未知参数
    @Override
    public Map<String, Object> inputSchema() {
        // 声明合法的可选筛选字段
        Map<String, Object> props = new LinkedHashMap<>();
        // 可选按分类筛选
        props.put("category", Map.of("type", "string", "maxLength", 100));
        // 可选按标题/文件名关键词筛选
        props.put("query", Map.of("type", "string", "maxLength", 200));
        // 返回完整 JSON Schema
        return Map.of(
                "type", "object",
                "required", List.of(),
                "additionalProperties", false,
                "properties", props
        );
    }

    // 定义输出结果说明书：返回文档总数和文档摘要数组
    @Override
    public Map<String, Object> outputSchema() {
        // 声明输出字段结构
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "count", Map.of("type", "integer"),
                        "documents", Map.of("type", "array")
                )
        );
    }

    // 查出当前员工有权查阅的全部文档，拼成一份清清爽爽的 Markdown 编号目录返回
    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        // 取出可选的分类过滤词
        String category = (String) arguments.get("category");
        // 取出可选的标题关键词
        String query = (String) arguments.get("query");
        // 通过文档服务按租户和权限拉取可见文档列表
        List<DocumentResponse> docs = documentService.listDocuments(
                context.principal(), null, category, null, query, context.targetWorkspaceId());

        // 用 StringBuilder 拼一份漂亮易读的 Markdown 编号清单给聊天界面和大模型看
        StringBuilder sb = new StringBuilder();
        // 先亮出总共有多少份有权看的文档
        sb.append("当前您有权访问的企业知识库文档共有 **").append(docs.size()).append(" 份**：\n\n");
        // 逐份列出标题、文件名、租户、权限级别、分类、索引状态和分块数量
        for (int i = 0; i < docs.size(); i++) {
            // 取出第 i 份文档信息
            DocumentResponse d = docs.get(i);
            // 写上序号、加粗标题和原始文件名
            sb.append(i + 1).append(". **").append(d.title()).append("** (`").append(d.fileName()).append("`)");
            // 如果带有公司空间名字（如全球管理员跨租户查看时），也标明所属公司
            if (d.workspaceName() != null && !d.workspaceName().isBlank()) {
                // 追加所属租户标签
                sb.append(" — 租户：`").append(d.workspaceName()).append("`");
            }
            // 追加权限、分类、处理状态和切出来的知识块数
            sb.append(" — 权限：`").append(d.accessLevel()).append("`，分类：`").append(d.category())
                    .append("`，状态：`").append(d.status()).append("`，分块数：").append(d.chunkCount()).append("\n");
        }

        // 同时整理一份紧凑的结构化文档字典列表供程序化读取和轨迹留痕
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

        // 返回执行结果：包含数量、结构化清单以及整理好的 Markdown 文字目录
        return new ToolExecutionResult(
                true,
                Map.of("count", docs.size(), "documents", compactDocs),
                sb.toString().trim()
        );
    }
}