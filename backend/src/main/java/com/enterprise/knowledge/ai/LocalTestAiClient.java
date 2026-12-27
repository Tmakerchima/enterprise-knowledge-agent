package com.enterprise.knowledge.ai;

// 引入 AI 通信模型、向量数学工具以及正则和集合等基础类
import com.enterprise.knowledge.ai.dto.AiDtos.*;
import com.enterprise.knowledge.common.util.VectorMathUtils;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Explicit offline deterministic AI provider (AI_PROVIDER=local-test) for automated testing
 * and no-API-key local preview. Always reports isConfigured()=false so /api/health never
 * misrepresents it as an external LLM.
 */
// 本地离线测试版 AI 客户端：不连外网大模型，专门用来在没密钥时算向量和做可靠摘录测试
public class LocalTestAiClient implements AiModelClient {

    // 查不到知识库证据时统一回复的“诚实拒答”防幻觉提示语
    public static final String REFUSAL_MESSAGE =
            "根据现有企业知识库资料，无法确认该问题。当前您有权访问的知识库文档中未包含足够且可验证的依据，建议联系相关部门核实或补充对应制度文档。";

    // 本地哈希向量固定生成 384 维数字坐标，兼顾精度和速度
    private static final int VECTOR_DIM = 384;
    // 用正则表达式从提示词里把带 [1] 来源：标记的知识库片段一块块抓出来
    private static final Pattern SOURCE_BLOCK_PATTERN = Pattern.compile(
            "\\[(\\d+)]\\s+来源：([^\\n]+)\\n([\\s\\S]*?)(?=\\n\\[\\d+]\\s+来源：|\\n===\\s*(?:END_SOURCES|TOOL_OUTPUT)\\s*===|$)"
    );
    // 用正则表达式从提示词里把工具算出的结果区块提取出来
    private static final Pattern TOOL_OUTPUT_PATTERN = Pattern.compile(
            "===\\s*TOOL_OUTPUT\\s*===\\n([\\s\\S]*?)(?=\\n===\\s*END_TOOL_OUTPUT\\s*===|$)"
    );

    // 用来估算字数和 Token 数量的小账房服务
    private final AiUsageService usageService;

    // 构造函数：把 Token 统计服务传进来存好
    public LocalTestAiClient(AiUsageService usageService) {
        // 保存用量统计服务引用
        this.usageService = usageService;
    }

    // 声明自己的名字叫 local-test（本地离线测试模式）
    @Override
    public String providerName() {
        // 返回固定的本地引擎名称
        return "local-test";
    }

    // 永远诚实告诉系统“我不是外网真大模型”，绝不冒充已配置 API Key
    @Override
    public boolean isConfigured() {
        // 离线模式固定返回 false
        return false;
    }

    // 报出本地摘录式对话模型的版本号名字
    @Override
    public String chatModelName() {
        // 返回本地对话模式名称
        return "local-test-extractive-v1";
    }

    // 报出本地 384 维字符哈希向量模型的名字
    @Override
    public String embeddingModelName() {
        // 返回本地向量模型名称
        return "local-test-ngram-hash-384d";
    }

    // 把一批文字全部转换成 384 维数字向量，方便后面算相似度
    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        // 记下开始计时的时间戳
        long start = System.currentTimeMillis();
        // 提前准备一个和文本数量一样大的向量清单
        List<double[]> vectors = new ArrayList<>(texts.size());
        // 初始化本次向量化估算的总 Token 数
        int totalTokens = 0;
        // 逐条遍历输入文字，一条一条算向量
        for (String text : texts) {
            // 把当前文字变成 384 维单位向量并加入清单
            vectors.add(computeEmbedding(text));
            // 累加这条文字估算消耗的 Token 数
            totalTokens += usageService.estimateTokens(text);
        }
        // 把向量列表、模型信息、零费用账单和耗时打包返回
        return new AiEmbeddingResponse(
                vectors,
                providerName(),
                embeddingModelName(),
                new TokenUsage(totalTokens, 0, totalTokens, BigDecimal.ZERO),
                System.currentTimeMillis() - start
        );
    }

    // 离线生成一段严格有据可查的知识库摘录回答
    @Override
    public AiChatResponse chat(AiChatRequest request) {
        // 记下开始生成回答的时间戳
        long start = System.currentTimeMillis();
        // 从上下文的证据片段和工具输出里拼出有依据的回答
        String answer = synthesizeGroundedAnswer(request);
        // 估算所有输入提示词一共占了多少 Token
        int promptTokens = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
        // 估算刚刚生成的回答占了多少 Token
        int completionTokens = usageService.estimateTokens(answer);
        // 打包返回回答内容、模型名、零费用统计和总耗时
        return new AiChatResponse(
                answer,
                providerName(),
                chatModelName(),
                new TokenUsage(promptTokens, completionTokens, promptTokens + completionTokens, BigDecimal.ZERO),
                System.currentTimeMillis() - start
        );
    }

    // 模拟“打字机”流式输出效果，把回答切成小段陆续吐给前端
    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        // 先一口气把完整的摘录回答算出来
        AiChatResponse response = chat(request);
        // 取出回答的正文内容
        String text = response.content();
        // 如果调用方给了接收回调且正文不为空，就分片推送
        if (tokenConsumer != null && text != null && !text.isEmpty()) {
            // 每次推送 12 个字符，模拟匀速打字
            int step = 12;
            // 按步长一小段一小段往后切
            for (int i = 0; i < text.length(); i += step) {
                // 算好这一段的结尾下标，防止超过文字总长度
                int end = Math.min(text.length(), i + step);
                // 把切出来的小段文字交出去实时展示
                tokenConsumer.accept(text.substring(i, end));
            }
        }
        // 全部吐完后把完整回答对象也返回给调用方记账
        return response;
    }

    // 核心算法：把任意中英文句子用特征哈希折算成 384 维方向向量
    public double[] computeEmbedding(String rawText) {
        // 先准备一个全是 0 的 384 维数组当空白画布
        double[] vec = new double[VECTOR_DIM];
        // 如果是空句子，直接返回零向量
        if (rawText == null || rawText.isBlank()) {
            // 返回空白零向量
            return vec;
        }
        // 把英文转小写、标点换成空格，方便拆出干干净净的单词
        String normalized = rawText.toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{Punct}\\s]+", " ")
                .trim();

        // 先提取英文单词和数字编码，按较高权重记入向量
        List<String> words = extractTokens(normalized);
        // 遍历每个提取出的英文或数字词条
        for (String token : words) {
            // 给这个单词打哈希并加上 2.0 的特征权重
            addHashedFeature(vec, "w:" + token, 2.0);
        }

        // 只保留纯中文汉字，用来切 1 字、2 字、3 字短语捕捉中文语义
        String cjkOnly = rawText.replaceAll("[^\\u4e00-\\u9fff]", "");
        // 逐个汉字往后滑动窗口提取中文片段
        for (int i = 0; i < cjkOnly.length(); i++) {
            // 切出单个汉字
            String uni = cjkOnly.substring(i, i + 1);
            // 跳过“的、了、是”这种没有信息量的常见虚字
            if (!isStopChar(uni)) {
                // 把有意义的单个汉字以 0.8 权重放进向量
                addHashedFeature(vec, "c1:" + uni, 0.8);
            }
            // 如果后面还有字，就切出连续两个字的双字词（最关键的中文词组）
            if (i + 1 < cjkOnly.length()) {
                // 截取相邻两个汉字
                String bi = cjkOnly.substring(i, i + 2);
                // 给双字词赋予 2.4 的高权重
                addHashedFeature(vec, "c2:" + bi, 2.4);
            }
            // 如果后面还有两个字，就再切出连续三个字的三字短语
            if (i + 2 < cjkOnly.length()) {
                // 截取相邻三个汉字
                String tri = cjkOnly.substring(i, i + 3);
                // 给三字短语赋予 1.8 的权重
                addHashedFeature(vec, "c3:" + tri, 1.8);
            }
        }

        // 把向量长度缩放到 1（归一化），这样算余弦相似度最准
        return VectorMathUtils.normalize(vec);
    }

    // 离线拼装回答：只依据检索出的知识库片段和工具结果，没证据就拒答
    private String synthesizeGroundedAnswer(AiChatRequest request) {
        // 把所有对话消息里的内容合并成一大段文本方便正则搜索
        String combinedContext = request.messages().stream()
                .map(AiMessage::content)
                .reduce("", (a, b) -> a + "\n" + b);

        // 先看看上下文里有没有附带计算器等工具的运行结果
        String toolOutput = null;
        // 用工具区块正则去匹配上下文
        Matcher toolMatcher = TOOL_OUTPUT_PATTERN.matcher(combinedContext);
        // 如果找到了工具输出块就把它截取出来
        if (toolMatcher.find()) {
            // 去掉首尾空白保存工具结果
            toolOutput = toolMatcher.group(1).trim();
        }

        // 准备一个列表装从上下文里解析出来的编号知识库片段
        List<SourceBlock> sources = new ArrayList<>();
        // 用资料来源正则依次扫描上下文
        Matcher matcher = SOURCE_BLOCK_PATTERN.matcher(combinedContext);
        // 每找到一条 [编号] 来源：... 就解析并收进列表
        while (matcher.find()) {
            // 取出方括号里的资料编号
            int idx = Integer.parseInt(matcher.group(1));
            // 取出这一条的来源标题栏
            String header = matcher.group(2).trim();
            // 取出这一条的资料正文
            String body = matcher.group(3).trim();
            // 封装成 SourceBlock 记录放进列表
            sources.add(new SourceBlock(idx, header, body));
        }

        // 如果既没找到可靠知识库证据，也没有工具结果，立刻诚实拒答防胡编
        if (!request.groundedEvidencePresent() && (toolOutput == null || toolOutput.isBlank())) {
            // 直接返回标准防幻觉拒答话术
            return REFUSAL_MESSAGE;
        }

        // 用 StringBuilder 像搭积木一样拼装最终 Markdown 回答
        StringBuilder answer = new StringBuilder();
        // 如果有工具计算结果，优先把它摆在回答最前面
        if (toolOutput != null && !toolOutput.isBlank()) {
            // 写入工具生成的精准结论
            answer.append(toolOutput);
            // 如果后面还有制度依据，就加一个小标题衔接
            if (!sources.isEmpty()) {
                // 追加制度依据小标题
                answer.append("\n\n**相关制度依据：**\n");
            }
        } else {
            // 没有工具输出时，直接用亲切的知识库汇总开头语
            answer.append("根据企业知识库检索结果，为您整理如下信息：\n\n");
        }

        // 如果提取到了知识库原文片段，挑最相关的几条展示给用户
        if (!sources.isEmpty()) {
            // 先从用户提问里拆出关键词，用来给原文每一行打相关性分
            Set<String> queryTerms = extractQueryKeyTerms(request.userQuery());
            // 记录已经塞进回答里的片段数量
            int included = 0;
            // 遍历所有候选原文片段
            for (SourceBlock src : sources) {
                // 最多只展示前 4 条最相关的来源，免得回答太长看不过来
                if (included >= 4) {
                    // 凑够 4 条就停止循环
                    break;
                }
                // 从这篇资料正文里挑出和问题最贴切的最多 10 行
                String focusedExtract = extractRelevantLines(src.body(), queryTerms, 10);
                // 万一没挑出高亮行，就兜底截取前 600 字正文
                if (focusedExtract.isBlank()) {
                    // 截断原文保底展示
                    focusedExtract = truncate(src.body(), 600);
                }
                // 把文件名包上反引号防止 Markdown 把下划线当成斜体
                String safeHeader = wrapFileNamesInBackticks(src.header());
                // 按 Markdown 三级标题拼接编号、来源标题和精选正文
                answer.append("### [")
                        .append(src.index())
                        .append("] ")
                        .append(safeHeader)
                        .append("\n\n")
                        .append(focusedExtract)
                        .append("\n\n");
                // 计数加一
                included++;
            }
            // 在末尾附上一句溯源说明，注明引用的编号范围
            answer.append("> 以上内容均严格基于已授权访问的企业知识库原文片段 [1]");
            // 如果引用了不止一条，把结尾编号也标成 [1]-[N]
            if (included > 1) {
                // 拼接结束编号范围
                answer.append("-[")
                        .append(included)
                        .append("]");
            }
            // 补全末尾说明句号
            answer.append(" 汇总生成。");
        } else if (toolOutput == null || toolOutput.isBlank()) {
            // 兜底检查：既没有原文也没有工具结果，依然返回拒答
            return REFUSAL_MESSAGE;
        }

        // 去掉首尾多余换行后返回最终拼好的回答
        return answer.toString().trim();
    }

    // 从大段原文里挑出最回答问题、最核心的几行（还会保护完整表格不裁断）
    private String extractRelevantLines(String body, Set<String> queryTerms, int maxLines) {
        // 按换行符把原文拆成一行一行的数组
        String[] rawLines = body.split("\\r?\\n");
        // 准备列表记录每一行的原行号、内容和得分
        List<ScoredLine> scored = new ArrayList<>();
        // 标记这段正文里有没有出现 Markdown 表格
        boolean hasTable = false;
        // 逐行打分
        for (int i = 0; i < rawLines.length; i++) {
            // 去掉当前行两头的空格
            String line = rawLines[i].trim();
            // 跳过空行和纯横线分隔符
            if (line.isEmpty() || line.equals("---")) {
                // 不参与评分，直接看下一行
                continue;
            }
            // 判断这一行是不是以竖线开头结尾的表格行
            boolean isTableLine = line.startsWith("|") && line.endsWith("|");
            // 只要看到一行表格就做好标记
            if (isTableLine) {
                // 记录正文包含表格
                hasTable = true;
            }
            // 初始得分设为 0
            double score = 0.0;
            // 转成小写方便和问题关键词做不区分大小写的匹配
            String lower = line.toLowerCase(Locale.ROOT);
            // 看看这一行命中了多少个用户提问里的关键词
            for (String term : queryTerms) {
                // 每命中一个关键词就给这一行加分（长词加更多）
                if (lower.contains(term)) {
                    // 两字以上加 2 分，单字加 0.6 分
                    score += term.length() >= 2 ? 2.0 : 0.6;
                }
            }
            // 表格行或包含数字（比如金额、天数标准）的行特别重要，额外加 0.5 分
            if (isTableLine || line.matches(".*\\d+.*")) {
                // 奖励制度标准数值行
                score += 0.5;
            }
            // 把打完分的这一行存入候选列表
            scored.add(new ScoredLine(i, line, score));
        }

        // 用 TreeSet 保存选中的行号，这样自动按文章原来的先后顺序排好
        Set<Integer> selectedOrders = new TreeSet<>();
        // 按得分从高到低排序，取前 maxLines 行
        scored.stream()
                .sorted((a, b) -> {
                    // 先比分数高低的倒序
                    int cmp = Double.compare(b.score(), a.score());
                    // 同分时保留原文靠前的那一行
                    return cmp != 0 ? cmp : Integer.compare(a.order(), b.order());
                })
                .limit(maxLines)
                .forEach(sl -> selectedOrders.add(sl.order()));

        // 如果选中了某一行表格，就把整张表格的表头和所有行全拉进来，防止表格残缺
        if (hasTable) {
            // 检查选中的行里有没有包含表格行
            boolean anyTableSelected = selectedOrders.stream()
                    .anyMatch(idx -> {
                        // 取出这一行内容
                        String l = rawLines[idx].trim();
                        // 判断是不是表格行
                        return l.startsWith("|") && l.endsWith("|");
                    });
            // 只要命中了表格的一行，就补全整张表
            if (anyTableSelected) {
                // 扫一遍原文，把所有表格行号都收进来
                for (int i = 0; i < rawLines.length; i++) {
                    // 去掉当前行空白
                    String l = rawLines[i].trim();
                    // 是表格行就无条件加入结果集合
                    if (l.startsWith("|") && l.endsWith("|")) {
                        // 加入选中行号集合
                        selectedOrders.add(i);
                    }
                }
            }
        }

        // 把所有选中的行按原文顺序重新拼成一段干净的文字
        StringBuilder sb = new StringBuilder();
        // 按行号从小到大遍历
        for (int idx : selectedOrders) {
            // 取出对应行的文字
            String line = rawLines[idx].trim();
            // 防御性跳过空行
            if (line.isEmpty()) continue;
            // 不是第一行时先补一个换行符
            if (!sb.isEmpty()) sb.append("\n");
            // 拼上这一行的正文
            sb.append(line);
        }
        // 返回挑选出来的精华段落
        return sb.toString();
    }

    // 给来源标题里的文件名（如 .md/.pdf）套上反引号，让前端渲染更整齐
    private String wrapFileNamesInBackticks(String header) {
        // 空标题直接返回空字符串
        if (header == null || header.isBlank()) {
            // 返回空串避免空指针
            return "";
        }
        // 只给还没包反引号的文件名加上反引号
        return header.replaceAll("(?<!`)([\\w.-]+\\.(?:md|pdf|docx|txt))(?!`)", "`$1`");
    }

    // 从用户的问题里提取出用于挑重点行的中英文关键词集合
    private Set<String> extractQueryKeyTerms(String query) {
        // 用有序集合去重保存关键词
        Set<String> terms = new LinkedHashSet<>();
        // 问题为空直接返回空集合
        if (query == null || query.isBlank()) {
            // 返回空集合
            return terms;
        }
        // 先转小写，提取长度至少为 2 的英文词和数字词
        String lower = query.toLowerCase(Locale.ROOT);
        // 遍历提取出的拉丁字母/数字词条
        for (String w : extractTokens(lower)) {
            // 只要长度够长就加入关键词表
            if (w.length() >= 2) {
                // 收入关键词集合
                terms.add(w);
            }
        }
        // 提取所有汉字，切成连续两字词组
        String cjk = query.replaceAll("[^\\u4e00-\\u9fff]", "");
        // 滑动窗口提取中文双字词
        for (int i = 0; i + 1 < cjk.length(); i++) {
            // 切出相邻两个汉字
            String bi = cjk.substring(i, i + 2);
            // 过滤掉“什么、多少、请问”这类太宽泛的疑问词
            if (!isStopBigram(bi)) {
                // 把有实际意义的中文双字词放进集合
                terms.add(bi);
            }
        }
        // 返回整理好的关键词集合
        return terms;
    }

    // 用正则抽取出英文单词、数字以及带点或横杠的编号
    private List<String> extractTokens(String text) {
        // 准备列表盛放切出来的词
        List<String> tokens = new ArrayList<>();
        // 匹配字母数字及中间夹点/下划线/横杠的组合
        Matcher m = Pattern.compile("[a-z0-9]+(?:[._-][a-z0-9]+)*").matcher(text);
        // 依次把匹配到的词装进列表
        while (m.find()) {
            // 加入当前匹配词
            tokens.add(m.group());
        }
        // 返回所有提取到的词条
        return tokens;
    }

    // 特征哈希技巧：把任意文字特征稳定地映射并累加到 384 个槽位里的某一个
    private void addHashedFeature(double[] vec, String feature, double weight) {
        // 算出这个特征字符串的整数哈希指纹
        int hash = feature.hashCode();
        // 对 384 取正余数，决定落在哪一个维度槽位
        int idx = Math.floorMod(hash, VECTOR_DIM);
        // 用哈希值的奇偶性决定加正权重还是负权重，减少碰撞干扰
        double sign = ((hash & 1) == 0) ? 1.0 : -1.0;
        // 把带正负号的权重累加到对应维度上
        vec[idx] += sign * weight;
    }

    // 判断是不是没有检索价值的中文常见虚字
    private boolean isStopChar(String ch) {
        // 只要在这个虚字清单里就返回 true 跳过
        return "的了吗呢啊是在有和与及或等为中上下对于把被让给向从到以这那我你他她它公公司司".contains(ch);
    }

    // 判断是不是提问里太泛滥的中文双字废词
    private boolean isStopBigram(String bi) {
        // 命中常见问句套话就返回 true 过滤掉
        return Set.of("多少", "什么", "怎么", "哪些", "请问", "可以", "需要", "是否", "公司", "员工", "规定", "分别").contains(bi);
    }

    // 超长文字截断小助手：超出字数就裁掉并在末尾加省略号
    private String truncate(String s, int max) {
        // 没超长就原样返回，超长就截取前 max 字并补省略号
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    // 内部小记录：保存从提示词解析出来的单条知识库引用（编号、标题、正文）
    private record SourceBlock(int index, String header, String body) {}
    // 内部小记录：保存原文中单行的行号、文字内容和相关度得分
    private record ScoredLine(int order, String line, double score) {}
}