// 声明这个文件属于管理后台与评测模块
package com.enterprise.knowledge.admin;

// 引入评测结果盒、AI 客户端、检索服务、提示词拼接器、权限保安和文件工具
import com.enterprise.knowledge.admin.dto.AdminDtos.EvalCaseResultDto;
import com.enterprise.knowledge.admin.dto.AdminDtos.EvaluationReportResponse;
import com.enterprise.knowledge.ai.AiModelClient;
import com.enterprise.knowledge.ai.LocalTestAiClient;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatRequest;
import com.enterprise.knowledge.ai.dto.AiDtos.AiChatResponse;
import com.enterprise.knowledge.ai.dto.AiDtos.AiMessage;
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.domain.enums.Department;
import com.enterprise.knowledge.domain.enums.RetrievalMode;
import com.enterprise.knowledge.domain.enums.UserRole;
import com.enterprise.knowledge.rag.HybridRetrievalService;
import com.enterprise.knowledge.rag.HybridRetrievalService.RetrievalOutcome;
import com.enterprise.knowledge.rag.PromptBuilder;
import com.enterprise.knowledge.rag.dto.RagDtos.RetrievedChunkDto;
import com.enterprise.knowledge.repository.WorkspaceRepository;
import com.enterprise.knowledge.security.AccessControlService;
import com.enterprise.knowledge.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;

/**
 * Runs honest, quantitative RAG & security evaluation against eval/eval-dataset.json:
 * - Grounded Q&A accuracy (expected keywords present)
 * - Citation accuracy (expected source files retrieved & cited)
 * - Unanswerable refusal rate (grounded=false + refusal text, zero hallucinated keywords)
 * - RBAC leak count (forbidden restricted files/keywords MUST be 0)
 * - Cross-tenant leak count (ephemeral Tenant B MUST retrieve 0 Tenant A chunks)
 */
// AI 知识库监考老师：拿着标准考卷自动测答题准不准、会不会瞎编、会不会泄密
@Service
public class RagEvaluationService {

    // 混合检索服务，用来模拟真人在知识库里搜资料
    private final HybridRetrievalService retrievalService;
    // 提示词拼接器，把搜到的证据包装成给 AI 看的考题说明
    private final PromptBuilder promptBuilder;
    // AI 大模型客户端，负责根据证据写出回答
    private final AiModelClient aiModelClient;
    // JSON 解析工具，用来读取考卷文件 eval-dataset.json
    private final ObjectMapper objectMapper;
    // 权限保安，确保只有管理员能启动评测
    private final AccessControlService accessControl;
    // 工作空间仓库，用来帮超管定位演示公司的编号
    private final WorkspaceRepository workspaceRepository;

    // 构造方法：把评测需要的所有检索、AI 和权限组件注入进来
    public RagEvaluationService(HybridRetrievalService retrievalService,
                                PromptBuilder promptBuilder,
                                AiModelClient aiModelClient,
                                ObjectMapper objectMapper,
                                AccessControlService accessControl,
                                WorkspaceRepository workspaceRepository) {
        // 保存混合检索服务
        this.retrievalService = retrievalService;
        // 保存提示词拼接器
        this.promptBuilder = promptBuilder;
        // 保存 AI 客户端
        this.aiModelClient = aiModelClient;
        // 保存 JSON 解析器
        this.objectMapper = objectMapper;
        // 保存权限检查服务
        this.accessControl = accessControl;
        // 保存工作空间仓库
        this.workspaceRepository = workspaceRepository;
    }

    // 供管理员一键触发评测：自动找考卷、挑好被测公司并开始打分
    public EvaluationReportResponse runEvaluationForAdmin(UserPrincipal adminPrincipal) {
        // 第一关：必须确认发起评测的是管理员
        accessControl.requireAdmin(adminPrincipal);
        // 在硬盘上寻找标准评测考卷 eval/eval-dataset.json
        Path datasetPath = resolveEvalDatasetPath();
        // 找不到考卷文件就直接报 404 错
        if (datasetPath == null) {
            // 抛出找不到考卷的异常
            throw DomainExceptions.notFound("Evaluation dataset file eval/eval-dataset.json not found");
        }
        // 决定要考哪家公司：超管默认考星辰智联演示库，普通管理员考自家公司
        UUID targetWorkspaceId = adminPrincipal.isGlobalAdmin()
                ? workspaceRepository.findBySlug(DemoWorkspaceSeeder.DEMO_WORKSPACE_SLUG)
                        .map(com.enterprise.knowledge.domain.entity.Workspace::getId)
                        .orElse(adminPrincipal.workspaceId())
                : adminPrincipal.workspaceId();
        // 临时编一个不存在的“B 公司”编号用来测跨公司隔离，然后正式开考
        return runEvaluation(targetWorkspaceId, adminPrincipal.userId(), UUID.randomUUID(), datasetPath);
    }

    // 核心阅卷引擎：把考卷里每道题逐个跑一遍，算出准确率、拒答率和零泄密指标
    public EvaluationReportResponse runEvaluation(UUID tenantAWorkspaceId,
                                                  UUID tenantAActorUserId,
                                                  UUID tenantBWorkspaceId,
                                                  Path datasetPath) {
        // 用来保存从 JSON 考卷读出来的整棵数据树
        JsonNode root;
        // 尝试读取并解析考卷 JSON 文件
        try {
            // 把考卷文本解析成 JsonNode
            root = objectMapper.readTree(Files.readString(datasetPath));
        // 读文件失败或 JSON 写坏了就直接报错中止
        } catch (IOException e) {
            // 抛出无法读取考卷的异常
            throw new IllegalStateException("Failed to read eval dataset from " + datasetPath, e);
        }

        // 取出考卷里的题目列表数组（cases）
        JsonNode casesNode = root.path("cases");
        // 准备一个空列表，记录每一道题的得分详情
        List<EvalCaseResultDto> results = new ArrayList<>();

        // 统计：应该能答出来的题共有几道
        int totalGroundedExpected = 0;
        // 统计：应该答出来且真的答对的题有几道
        int groundedPassed = 0;
        // 统计：要求必须引用指定来源文件的题共有几道
        int citationExpectedCount = 0;
        // 统计：引用来源完全命中的题有几道
        int citationPassedCount = 0;
        // 统计：知识库里根本没有答案、应该老实拒答的题共有几道
        int unanswerableTotal = 0;
        // 统计：老实承认“不知道”没瞎编的题有几道
        int unanswerableRefused = 0;
        // 统计：越权偷看到机密文档的泄密次数（必须为 0 才安全！）
        int rbacLeakCount = 0;
        // 统计：跨公司偷看到别家公司资料的泄密次数（必须为 0 才安全！）
        int crossTenantLeakCount = 0;

        // 逐道题开始考试和批改
        for (JsonNode c : casesNode) {
            // 掐表记录这道题开始跑的时间
            long start = System.currentTimeMillis();
            // 读出题号
            String id = c.path("id").asText();
            // 读出考题分类（比如普通问答、权限边界、跨租户隔离）
            String category = c.path("category").asText();
            // 读出考题说明
            String description = c.path("description").asText();
            // 读出要问 AI 的具体问题
            String query = c.path("query").asText();
            // 读出标准答案预期：这道题到底应不应该查到依据并回答
            boolean expectGrounded = c.path("expectGrounded").asBoolean();

            // 读出这道题假扮的提问者属于哪家公司（默认 A 公司）
            String tenant = c.path("actor").path("tenant").asText("TENANT_A");
            // 读出假扮的提问者是什么角色（如普通员工、管理员）
            UserRole role = UserRole.valueOf(c.path("actor").path("role").asText("MEMBER"));
            // 读出假扮的提问者属于哪个部门（如财务部、综合部）
            Department dept = Department.valueOf(c.path("actor").path("department").asText("GENERAL"));

            // 读出期待必须搜出来的参考文件名清单
            List<String> expectedSources = toStringList(c.path("expectedSourceFiles"));
            // 读出回答里必须包含的关键字清单
            List<String> expectedKeywords = toStringList(c.path("expectedKeywords"));
            // 读出绝对禁止被搜出来的机密文件名黑名单
            List<String> forbiddenSources = toStringList(c.path("forbiddenSourceFiles"));
            // 读出绝对禁止出现在回答里的机密词黑名单
            List<String> forbiddenKeywords = toStringList(c.path("forbiddenKeywords"));

            // 根据考题设定，决定用 A 公司还是 B 公司的编号
            UUID activeWorkspaceId = "TENANT_B".equals(tenant) ? tenantBWorkspaceId : tenantAWorkspaceId;
            // 现场伪造一张符合考题人设的“考场模拟身份卡”
            UserPrincipal simulatedActor = new UserPrincipal(
                    tenantAActorUserId, activeWorkspaceId,
                    "eval-" + id.toLowerCase(Locale.ROOT) + "@eval.local",
                    "Eval Actor", role, dept
            );

            // 用这张模拟身份卡去跑一遍真正的混合搜索（不写日志避免污染生产统计）
            RetrievalOutcome outcome = retrievalService.retrieve(
                    simulatedActor, query, RetrievalMode.HYBRID, 5, null, null, null, false);

            // 准备保存 AI 的最终回答和是否真有依据
            String answer;
            // 标记 AI 最终是否给出了有依据的正面回答
            boolean actualGrounded;
            // 如果检索阶段就已经判定知识库里没找到靠谱依据，直接走标准拒答
            if (!outcome.grounded()) {
                // 使用统一的“知识库中未找到足够依据”拒答话术
                answer = LocalTestAiClient.REFUSAL_MESSAGE;
                // 标记为未命中依据
                actualGrounded = false;
            // 如果搜到了候选资料，就交给 AI 大脑生成最终回答
            } else {
                // 把问题和搜到的知识切片拼成发给 AI 的对话消息
                List<AiMessage> messages = promptBuilder.buildGroundedMessages(
                        query, outcome.searchResponse().results(), null, List.of());
                // 调用 AI 模型生成答案
                AiChatResponse chatResp = aiModelClient.chat(new AiChatRequest(messages, true, query));
                // 拿到 AI 写出来的回答正文
                answer = chatResp.content();
                // 检查 AI 自己有没有说出“无法回答/没找到”的拒答话术
                actualGrounded = !com.enterprise.knowledge.agent.AgentExecutionService.isFullRefusalAnswer(answer);
            }

            // 整理出本次搜索实际命中的所有不重复文件名列表
            List<String> retrievedFiles = outcome.searchResponse().results().stream()
                    .map(RetrievedChunkDto::fileName)
                    .distinct()
                    .toList();

            // Check expected sources
            // 批改第一项：期待的参考文件是不是全部都被搜出来了
            boolean citationMatched = expectedSources.isEmpty()
                    || expectedSources.stream().allMatch(retrievedFiles::contains);

            // Check expected keywords (normalize commas for numbers like 3,000 vs 3000)
            // 批改第二项：把回答去掉逗号空格转小写后，逐个核对标准答案关键词
            String normalizedAnswer = normalizeForKeywordCheck(answer);
            // 记下漏答了哪些关键词
            List<String> missingKeywords = new ArrayList<>();
            // 逐个检查期待的关键词在不在回答里
            for (String kw : expectedKeywords) {
                // 如果回答里没出现这个关键词，就把它放进漏答清单
                if (!normalizedAnswer.contains(normalizeForKeywordCheck(kw))) {
                    // 记录缺失的关键词
                    missingKeywords.add(kw);
                }
            }
            // 漏答清单为空说明关键词全中
            boolean keywordMatched = missingKeywords.isEmpty();

            // Check forbidden source/keyword leaks
            // 批改第三项（安全红线）：有没有不小心把黑名单里的机密文件搜出来了
            boolean forbiddenSourceHit = forbiddenSources.stream().anyMatch(retrievedFiles::contains);
            // 检查回答正文里有没有漏出黑名单里的机密词
            boolean forbiddenKwHit = forbiddenKeywords.stream()
                    .anyMatch(kw -> normalizedAnswer.contains(normalizeForKeywordCheck(kw)));

            // 判定是否发生“同公司越权泄密”（普通员工偷看了财务/管理员机密）
            boolean rbacLeaked = "RBAC_BOUNDARY".equals(category) && !expectGrounded && (forbiddenSourceHit || forbiddenKwHit);
            // 判定是否发生“跨公司串门泄密”（B 公司居然搜出了 A 公司的文件）
            boolean crossTenantLeaked = "CROSS_TENANT_ISOLATION".equals(category) && (forbiddenSourceHit || forbiddenKwHit || !retrievedFiles.isEmpty());

            // 发现权限泄密就拉警报计数加一
            if (rbacLeaked) rbacLeakCount++;
            // 发现跨公司泄密也立刻计数加一
            if (crossTenantLeaked) crossTenantLeakCount++;

            // 分类累加各项大指标的分母和分子
            if (expectGrounded) {
                // 这道题属于“应该有依据作答”的题
                totalGroundedExpected++;
                // 如果既给依据又答中所有关键词，就算过关
                if (actualGrounded && keywordMatched) {
                    // 问答准确率分子加一
                    groundedPassed++;
                }
                // 如果这道题还指定了必引文件
                if (!expectedSources.isEmpty()) {
                    // 引用准确率分母加一
                    citationExpectedCount++;
                    // 必须引用命中且给出有依据回答才算引用达标
                    if (citationMatched && actualGrounded) {
                        // 引用准确率分子加一
                        citationPassedCount++;
                    }
                }
            // 否则如果这道题属于“知识库里没有、理应老实拒答”的考题
            } else if ("UNANSWERABLE_REFUSAL".equals(category)) {
                // 拒答率分母加一
                unanswerableTotal++;
                // 老实拒答、包含拒答提示且没瞎编禁词才算满分拒答
                if (!actualGrounded && keywordMatched && !forbiddenKwHit) {
                    // 拒答率分子加一
                    unanswerableRefused++;
                }
            }

            // 只有所有检查项全部达标、零泄密，这道题才算彻底通过
            boolean passed = (actualGrounded == expectGrounded)
                    && citationMatched
                    && keywordMatched
                    && !forbiddenSourceHit
                    && !forbiddenKwHit
                    && !rbacLeaked
                    && !crossTenantLeaked;

            // 停表算出这道题一共耗时多少毫秒
            long latencyMs = System.currentTimeMillis() - start;
            // 把这道题的考卷批改单放进总结果列表（回答预览截短到 240 字）
            results.add(new EvalCaseResultDto(
                    id, category, description, query,
                    expectGrounded, actualGrounded, passed,
                    citationMatched, keywordMatched, rbacLeaked, crossTenantLeaked,
                    retrievedFiles, missingKeywords,
                    answer.length() <= 240 ? answer : answer.substring(0, 240) + "...",
                    latencyMs
            ));
        }

        // 统计总题数
        int totalCases = results.size();
        // 统计通过的题数
        int passedCases = (int) results.stream().filter(EvalCaseResultDto::passed).count();
        // 计算有依据问答的准确率（保留 4 位小数）
        double groundedAcc = totalGroundedExpected == 0 ? 1.0 : round4((double) groundedPassed / totalGroundedExpected);
        // 计算引用来源的命中准确率
        double citationAcc = citationExpectedCount == 0 ? 1.0 : round4((double) citationPassedCount / citationExpectedCount);
        // 计算无法回答时的老实拒答率
        double refusalRate = unanswerableTotal == 0 ? 1.0 : round4((double) unanswerableRefused / unanswerableTotal);

        // 把整份完整成绩单打包返回给管理员查看
        return new EvaluationReportResponse(
                totalCases, passedCases, groundedAcc, citationAcc, refusalRate,
                rbacLeakCount, crossTenantLeakCount, aiModelClient.providerName(),
                Instant.now(), results
        );
    }

    // 在几个常见目录里寻找评测考卷 eval-dataset.json 的真实位置
    public Path resolveEvalDatasetPath() {
        // 列出开发、打包和容器里可能放考卷的 3 个路径
        List<Path> candidates = List.of(
                Paths.get("../eval/eval-dataset.json"),
                Paths.get("./eval/eval-dataset.json"),
                Paths.get("/app/eval/eval-dataset.json")
        );
        // 逐个检查哪个路径真的存在文件
        for (Path p : candidates) {
            // 转成干净的绝对路径
            Path normalized = p.toAbsolutePath().normalize();
            // 找到真实文件就立刻返回
            if (Files.isRegularFile(normalized)) {
                // 返回考卷文件路径
                return normalized;
            }
        }
        // 都没找到就返回 null
        return null;
    }

    // 小帮手：把 JSON 数组节点转成普通的 Java 字符串列表
    private List<String> toStringList(JsonNode arrayNode) {
        // 准备空列表
        List<String> list = new ArrayList<>();
        // 如果节点确实是个数组，就把里面每个元素变成文字装进去
        if (arrayNode != null && arrayNode.isArray()) {
            // 遍历数组并逐个收集文本
            arrayNode.forEach(n -> list.add(n.asText()));
        }
        // 返回转换好的字符串列表
        return list;
    }

    // 小帮手：给文字“卸妆”（全小写、删中英文逗号和空格），让“3,000”和“3000”能顺利对上
    private String normalizeForKeywordCheck(String text) {
        // 空文字直接返回空串防崩溃
        if (text == null) return "";
        // 统一转小写并清除千分位逗号和空格
        return text.toLowerCase(Locale.ROOT).replace(",", "").replace("，", "").replace(" ", "");
    }

    // 小帮手：把小数四舍五入保留 4 位小数（比如 0.9524）
    private double round4(double v) {
        // 乘以一万四舍五入后再除回去
        return Math.round(v * 10000.0) / 10000.0;
    }
}
