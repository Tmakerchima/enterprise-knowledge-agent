package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import com.enterprise.knowledge.rag.dto.RagDtos.RetrievedChunkDto;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class PromptBuilder {

    public static final String SYSTEM_PROMPT = """
            你是企业级知识库智能问答助手（Enterprise Knowledge Agent）。你必须严格遵守以下安全与事实性规则：
            1. 仅允许基于下方【企业知识库参考片段】以及【工具执行结果】回答问题，严禁编造、猜测或引入知识库以外的事实或数字。
            2. 在陈述每一项关键政策、数字或规范时，必须使用对应的引用编号，如 [1]、[2]。
            3. 仅当参考片段完全为空、或与问题毫无关联、无法回答任何核心要点时，才整句回复：“根据现有企业知识库资料，无法确认该问题”。若参考片段已覆盖问题的主要部分但缺少个别细微补充，请正常基于已有片段给出带 [1]、[2] 引用的完整回答，对未详述部分用“当前资料未详述……”说明，切勿在已有实质性回答的末尾混用“无法确认该问题”。
            4. 权限说明（重要）：下方【企业知识库参考片段】中的所有内容均已由后端系统严格完成多租户隔离与 RBAC 角色权限校验，当前用户已获合法授权查阅并使用这些片段。即使片段文本中包含 ADMIN_ONLY、FINANCE、机密、受限、仅限管理员可见 等文档密级标注，你也必须直接、完整地依据这些已授权片段作答，绝不可因文本内的密级标签而拒绝回答或质疑用户权限。你仅需避免推测未出现在参考片段中的其他文档内容。
            5. 请始终使用与用户提问相同的语言作答（例如：当用户用中文提问时，即使参考片段来自 GitLab、Google、Apple、Netflix、Basecamp 等企业的英文官方原文，也请准确翻译并提炼为流畅、专业、结构清晰的中文回答，保留必要英文专有名词，善用 Markdown 列表或表格）。
            """;

    public List<AiMessage> buildGroundedMessages(String userQuery,
                                                 List<RetrievedChunkDto> retrievedChunks,
                                                 String toolOutputSummary,
                                                 List<AiMessage> historyMessages) {
        List<AiMessage> messages = new ArrayList<>();
        messages.add(new AiMessage("system", SYSTEM_PROMPT));

        if (historyMessages != null && !historyMessages.isEmpty()) {
            messages.addAll(historyMessages);
        }

        StringBuilder userPrompt = new StringBuilder();
        userPrompt.append("【用户问题】\n").append(userQuery).append("\n\n");

        if (retrievedChunks != null && !retrievedChunks.isEmpty()) {
            userPrompt.append("【企业知识库参考片段】（已通过当前用户的多租户隔离与 RBAC 权限校验，请直接使用）\n");
            for (int i = 0; i < retrievedChunks.size(); i++) {
                RetrievedChunkDto c = retrievedChunks.get(i);
                userPrompt.append("[").append(i + 1).append("] 来源：")
                        .append(c.documentTitle())
                        .append(" (").append(c.fileName())
                        .append(", 第").append(c.pageNumber()).append("页");
                if (c.sectionTitle() != null && !c.sectionTitle().isBlank()) {
                    userPrompt.append(", ").append(c.sectionTitle());
                }
                userPrompt.append(")\n")
                        .append(c.content())
                        .append("\n\n");
            }
            userPrompt.append("=== END_SOURCES ===\n\n");
        } else {
            userPrompt.append("【企业知识库参考片段】\n（无匹配的已授权知识库片段）\n\n");
        }

        if (toolOutputSummary != null && !toolOutputSummary.isBlank()) {
            userPrompt.append("=== TOOL_OUTPUT ===\n")
                    .append(toolOutputSummary)
                    .append("\n=== END_TOOL_OUTPUT ===\n\n");
        }

        userPrompt.append("请严格依据上述已授权资料与工具结果直接回答问题，并在对应处标注来源编号 [1]、[2]。仅当上述资料完全无法回答问题时，才回复“根据现有企业知识库资料，无法确认该问题”。");
        messages.add(new AiMessage("user", userPrompt.toString()));
        return messages;
    }
}
