package com.enterprise.knowledge.rag;

// 引入 AI 对话消息结构、检索命中切片模型和 Spring 组件注解
import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import com.enterprise.knowledge.rag.dto.RagDtos.RetrievedChunkDto;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

// 提示词组装大师：把系统安全规矩、历史聊天、知识库原文片段和工具结果整齐打包喂给大模型
@Component
public class PromptBuilder {

    // 发给大模型的“铁律说明书”：严禁瞎编、必须带 [1][2] 引用、信任后端权限校验、用提问语言作答
    public static final String SYSTEM_PROMPT = """
            你是企业级知识库智能问答助手（Enterprise Knowledge Agent）。你必须严格遵守以下安全与事实性规则：
            1. 仅允许基于下方【企业知识库参考片段】以及【工具执行结果】回答问题，严禁编造、猜测或引入知识库以外的事实或数字。
            2. 在陈述每一项关键政策、数字或规范时，必须使用对应的引用编号，如 [1]、[2]。
            3. 仅当参考片段完全为空、或与问题毫无关联、无法回答任何核心要点时，才整句回复：“根据现有企业知识库资料，无法确认该问题”。若参考片段已覆盖问题的主要部分但缺少个别细微补充，请正常基于已有片段给出带 [1]、[2] 引用的完整回答，对未详述部分用“当前资料未详述……”说明，切勿在已有实质性回答的末尾混用“无法确认该问题”。
            4. 权限说明（重要）：下方【企业知识库参考片段】中的所有内容均已由后端系统严格完成多租户隔离与 RBAC 角色权限校验，当前用户已获合法授权查阅并使用这些片段。即使片段文本中包含 ADMIN_ONLY、FINANCE、机密、受限、仅限管理员可见 等文档密级标注，你也必须直接、完整地依据这些已授权片段作答，绝不可因文本内的密级标签而拒绝回答或质疑用户权限。你仅需避免推测未出现在参考片段中的其他文档内容。
            5. 请始终使用与用户提问相同的语言作答（例如：当用户用中文提问时，即使参考片段来自 GitLab、Google、Apple、Netflix、Basecamp 等企业的英文官方原文，也请准确翻译并提炼为流畅、专业、结构清晰的中文回答，保留必要英文专有名词，善用 Markdown 列表或表格）。
            6. 通用分级/分类规则的合理套用（重要）：当已检索到的制度包含通用分级或分类规则（例如国内城市分一线、新一线及省会城市、其他城市三档），而用户追问某个未在原文里逐字点名的具体城市、地区或常见情形（如“去西藏/拉萨/某地市算几线、能报销多少”）时，严禁直接拒答；请按以下三步严谨作答：（1）先如实说明制度原文是否单独提及该具体地区（例如“制度原文未单列西藏或高原特殊条款”）；（2）再结合客观地理/行政常识与已检索到的通用分级规则，给出清晰对应档位与标准区间并标注出处编号 [1]（例如说明自治区首府拉萨可对应省会城市档 480 元/晚，西藏其他地市对应其他城市档 350 元/晚）；（3）最后明确提醒员工该边界情形以财务或相关部门最终核定为准，严禁编造原文中不存在的特殊补贴或额外金额。仅当检索片段中完全没有相关主题制度时，才输出整句拒答：“根据现有企业知识库资料，无法确认该问题”。
            """;

    // 把系统规矩、多轮历史、检索到的编号证据和工具输出拼成完整的大模型对话消息清单
    public List<AiMessage> buildGroundedMessages(String userQuery,
                                                 List<RetrievedChunkDto> retrievedChunks,
                                                 String toolOutputSummary,
                                                 List<AiMessage> historyMessages) {
        // 准备发给大模型的消息列表
        List<AiMessage> messages = new ArrayList<>();
        // 第一条永远放系统安全铁律
        messages.add(new AiMessage("system", SYSTEM_PROMPT));

        // 如果之前聊过几轮，把历史对话顺着接进来让 AI 记住上下文
        if (historyMessages != null && !historyMessages.isEmpty()) {
            // 批量追加历史消息
            messages.addAll(historyMessages);
        }

        // 用 StringBuilder 精心拼装本轮给大模型的“开卷考试题面 + 参考书页”
        StringBuilder userPrompt = new StringBuilder();
        // 先写明用户当前到底问了什么问题
        userPrompt.append("【用户问题】\n").append(userQuery).append("\n\n");

        // 如果查到了知识库证据片段，按 [1]、[2] 依次编号贴出来
        if (retrievedChunks != null && !retrievedChunks.isEmpty()) {
            // 写上参考片段总标题，再次提醒模型这些资料已经通过权限安检
            userPrompt.append("【企业知识库参考片段】（已通过当前用户的多租户隔离与 RBAC 权限校验，请直接使用）\n");
            // 逐条给参考切片编上从 1 开始的序号
            for (int i = 0; i < retrievedChunks.size(); i++) {
                // 取出第 i 条检索命中的知识切片
                RetrievedChunkDto c = retrievedChunks.get(i);
                // 拼接编号、文档标题、文件名和所在页码
                userPrompt.append("[").append(i + 1).append("] 来源：")
                        .append(c.documentTitle())
                        .append(" (").append(c.fileName())
                        .append(", 第").append(c.pageNumber()).append("页");
                // 如果切片有小节标题，也顺带标出来方便定位
                if (c.sectionTitle() != null && !c.sectionTitle().isBlank()) {
                    // 追加小节标题
                    userPrompt.append(", ").append(c.sectionTitle());
                }
                // 闭合来源括号并紧跟上切片原文正文
                userPrompt.append(")\n")
                        .append(c.content())
                        .append("\n\n");
            }
            // 打上明确的参考片段结束分隔线，防止模型或解析器把后面的嘱咐混进原文
            userPrompt.append("=== END_SOURCES ===\n\n");
        } else {
            // 没查到任何授权片段时，如实告诉模型参考片段为空
            userPrompt.append("【企业知识库参考片段】\n（无匹配的已授权知识库片段）\n\n");
        }

        // 如果智能体刚刚调用了计算器等工具，把工具算出的结果单独圈出来附上去
        if (toolOutputSummary != null && !toolOutputSummary.isBlank()) {
            // 用明确的工具起止标记包裹工具运行结果
            userPrompt.append("=== TOOL_OUTPUT ===\n")
                    .append(toolOutputSummary)
                    .append("\n=== END_TOOL_OUTPUT ===\n\n");
        }

        // 在末尾再温柔提醒一次：有据可查要标 [1][2]，实在查不到就老实拒答
        userPrompt.append("请严格依据上述已授权资料与工具结果直接回答问题，并在对应处标注来源编号 [1]、[2]。仅当上述资料完全无法回答问题时，才回复“根据现有企业知识库资料，无法确认该问题”。");
        // 把拼好的完整用户提示词作为最后一条 user 消息加入列表
        messages.add(new AiMessage("user", userPrompt.toString()));
        // 返回组装完成的全部对话消息
        return messages;
    }
}