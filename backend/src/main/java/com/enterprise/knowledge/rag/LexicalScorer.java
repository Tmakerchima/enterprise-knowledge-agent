package com.enterprise.knowledge.rag;

// 引入轻量级知识切片视图、Spring 组件注解以及正则和集合工具类
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Memory-efficient CJK + Latin BM25 / TF-IDF lexical scorer and concept-coverage analyzer.
 * Uses compact int[][] term-frequency matrices over lightweight ChunkLexicalProjection
 * (avoiding duplicate corpus String retention at 2,500-10,000+ chunks).
 */
// 省内存版中英文 BM25 关键词打分器：专门数每个知识切片里命中了多少核心字词、词频有多高、覆盖有多全
@Component
public class LexicalScorer {

    // 用来匹配英文单词、数字编号和带横杠/点号缩写的正则（比如 p1、sla、20000）
    private static final Pattern ALNUM_TOKEN = Pattern.compile("[a-z0-9]+(?:[._-][a-z0-9]+)*");
    // 用来匹配连续中文汉字片段的正则
    private static final Pattern CJK_SEQ = Pattern.compile("[\\u4e00-\\u9fff]+");

    // 停用词黑名单：过滤掉“公司、员工、怎么、多少”这些几乎每篇都出现、帮不上忙的套话词
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "what", "how", "are", "was", "were",
            "公司", "企业", "员工", "制度", "政策", "规定", "管理", "多少", "什么", "怎么", "怎样", "哪些",
            "分别", "可以", "需要", "是否", "请问", "必须", "应该", "有什么", "有哪些", "有区别", "区别",
            "以及", "或者", "关于", "其中", "属于", "如何", "星辰", "智联", "科技", "有限", "我们", "你们",
            "标准", "要求", "条件", "超过", "以上", "以下", "之内", "以内", "多少天", "多少钱", "哪几天",
            "一天", "几天", "多久", "是谁", "由谁", "如何填", "怎么填", "是什么"
    );

    // 单块切片的词法打分成绩单：含切片本体、归一化 BM25 分、关键词覆盖率和命中词个数
    public record LexicalResult(
            // 参与打分的知识切片视图
            ChunkLexicalProjection chunk,
            // 归一化并校准到 0~1 之间的 BM25 关键词得分
            double bm25Normalized,
            // 问题关键词在这块切片中出现的覆盖比例（0~1）
            double termCoverage,
            // 这块切片实际命中的不重复关键词数量
            int matchedDistinctTerms
    ) {}

    // 从一段中英文文本里提炼出最有辨识度的核心关键词列表
    public List<String> extractDistinctiveTerms(String text) {
        // 空文本直接返回空列表
        if (text == null || text.isBlank()) {
            // 返回空列表
            return List.of();
        }
        // 转成小写统一匹配英文和数字词
        String lower = text.toLowerCase(Locale.ROOT);
        // 用有序集合去重，同时保留词语原本的出现顺序
        LinkedHashSet<String> terms = new LinkedHashSet<>();

        // 第一步：提取所有有意义的英文词、缩写和纯数字（如 p1、sla、gitlab、20000）
        Matcher alnum = ALNUM_TOKEN.matcher(lower);
        // 逐个扫描匹配到的英文或数字词
        while (alnum.find()) {
            // 去掉可能夹杂的逗号（比如 20,000）
            String tok = alnum.group().replace(",", "");
            // 过滤掉停用词，并确保英文至少 2 个字母或纯数字
            if (!STOP_WORDS.contains(tok) && (tok.length() >= 2 || tok.matches("[0-9]+"))) {
                // 收进核心关键词集合
                terms.add(tok);
            }
        }

        // 第二步：把连续的中文汉字切成相邻的两字词组（中文检索的黄金粒度）
        Matcher cjk = CJK_SEQ.matcher(text);
        // 扫描每一段连续汉字
        while (cjk.find()) {
            // 取出当前连续汉字串
            String seg = cjk.group();
            // 削掉头尾挂着的“的、了、吗、是、在”等无意义虚字
            String cleaned = seg.replaceAll("^[的了吗呢啊是在有和与及或为中把被让给向从到这那]+|[的了吗呢啊是在有和与及或为中把被让给向从到这那]+$", "");
            // 剩下不足两个字就跳过
            if (cleaned.length() < 2) {
                // 不足以组成双字词，看下一段
                continue;
            }
            // 用 2 字滑动窗口依次切出中文双字词
            for (int i = 0; i + 1 < cleaned.length(); i++) {
                // 切出相邻的两个汉字
                String bi = cleaned.substring(i, i + 2);
                // 既不在停用词表里，又不包含边界虚字，才算真正的好关键词
                if (!STOP_WORDS.contains(bi) && !containsBoundaryStopChar(bi)) {
                    // 加入核心关键词集合
                    terms.add(bi);
                }
            }
        }
        // 转成 List 返回
        return new ArrayList<>(terms);
    }

    // 简化入口：不带双语扩展词，直接按原问题给整个候选切片库打分
    public Map<UUID, LexicalResult> scoreAll(String query, List<ChunkLexicalProjection> corpus) {
        // 委托给带扩展别名参数的完整打分方法
        return scoreAll(query, List.of(), corpus);
    }

    // 核心 BM25 引擎：结合原问题词 + 中英翻译别名，用紧凑数字矩阵一口气给上千块切片高效打分
    public Map<UUID, LexicalResult> scoreAll(String query, List<String> expandedAliasTerms, List<ChunkLexicalProjection> corpus) {
        // 提前按语料库大小预分配结果哈希表容量，减少扩容开销
        Map<UUID, LexicalResult> results = new HashMap<>(corpus == null ? 0 : (int) (corpus.size() / 0.75f) + 1);
        // 候选库为空就直接交回空表
        if (corpus == null || corpus.isEmpty()) {
            // 返回空结果表
            return results;
        }
        // 提取原问题中的核心词条
        List<String> originalTerms = extractDistinctiveTerms(query);
        // 用有序集合把原问题词和扩展英文别名合并去重
        LinkedHashSet<String> mergedTerms = new LinkedHashSet<>(originalTerms);
        // 单独记录真正新增进来的干净英文别名
        List<String> cleanAliases = new ArrayList<>();
        // 如果传入了双语扩展别名就逐个规范化后合并
        if (expandedAliasTerms != null) {
            // 遍历每个英文扩展词
            for (String alias : expandedAliasTerms) {
                // 跳过空白项
                if (alias != null && !alias.isBlank()) {
                    // 去空格转小写
                    String norm = alias.trim().toLowerCase(Locale.ROOT);
                    // 不和原问题词重复时才追加进来
                    if (!mergedTerms.contains(norm)) {
                        // 加入总词表
                        mergedTerms.add(norm);
                        // 加入别名计数列表
                        cleanAliases.add(norm);
                    }
                }
            }
        }
        // 转成按索引访问飞快的列表
        List<String> allTerms = new ArrayList<>(mergedTerms);
        // 记住原问题词的数量（前 origCount 个是原词，后面是扩展别名）
        int origCount = originalTerms.size();
        // 记住扩展别名的数量
        int aliasCount = cleanAliases.size();

        // 如果一个有效关键词都没提炼出来，所有切片统一记 0 分返回
        if (allTerms.isEmpty()) {
            // 遍历语料库填零分
            for (ChunkLexicalProjection chunk : corpus) {
                // 写入零分成绩单
                results.put(chunk.id(), new LexicalResult(chunk, 0.0, 0.0, 0));
            }
            // 直接返回
            return results;
        }

        // 记录候选切片总数 n 和词条总数 termCount
        int n = corpus.size();
        // 词条列数
        int termCount = allTerms.size();
        // df[t] 记录第 t 个词一共出现在多少块不同切片里（文档频率）
        int[] df = new int[termCount];
        // tfMatrix[i][t] 用极省内存的整数矩阵记录第 i 块切片里第 t 个词出现了几次
        int[][] tfMatrix = new int[n][termCount];
        // 记录每块切片的字符长度，用来抵消长文章占便宜的偏差
        int[] docLengths = new int[n];
        // 累计所有切片总长度，方便算平均长度
        long totalLen = 0L;

        // 第一遍扫描：统计每块切片的长度以及每个词出现的次数（临时小写字符串用完立刻被回收，超省内存！）
        for (int i = 0; i < n; i++) {
            // 取出第 i 块切片
            ChunkLexicalProjection chunk = corpus.get(i);
            // 把小节标题和正文拼在一起转小写并去掉数字逗号，构造检索文本
            String searchable = ((chunk.sectionTitle() == null ? "" : chunk.sectionTitle() + " ")
                    + (chunk.content() == null ? "" : chunk.content()))
                    .toLowerCase(Locale.ROOT)
                    .replace(",", "");
            // 长度至少记为 1，防止后面除以 0
            int len = Math.max(1, searchable.length());
            // 记录当前切片长度
            docLengths[i] = len;
            // 累加正文长度用于计算平均文档长度
            totalLen += chunk.content() == null ? 0 : chunk.content().length();

            // 统计每个关键词在这块切片里出现了几次
            for (int t = 0; t < termCount; t++) {
                // 计算第 t 个词在当前文本里的出现次数
                int tf = countOccurrences(searchable, allTerms.get(t));
                // 只要出现过就记进矩阵，并把该词的文档频率加 1
                if (tf > 0) {
                    // 记录词频
                    tfMatrix[i][t] = tf;
                    // 包含该词的切片数加 1
                    df[t]++;
                }
            }
        }

        // 算出整个候选库的平均切片长度
        double avgLen = Math.max(1.0, (double) totalLen / n);
        // BM25 经典词频饱和参数 k1（控制同一个词多出现几次时加分逐渐放缓）
        double k1 = 1.5;
        // BM25 经典长度惩罚参数 b（控制长文章不要靠字多占便宜）
        double b = 0.75;
        // 累计原问题词的理论最高 IDF 总和，用来做分数标尺
        double maxTheoreticalOrig = 0.0;
        // 存放每个关键词的稀缺度权重（IDF，越少见的词越值钱）
        double[] idfArr = new double[termCount];

        // 计算每个关键词的加权 IDF（稀缺度越高、越专业，分值越重）
        for (int t = 0; t < termCount; t++) {
            // 取出第 t 个词
            String term = allTerms.get(t);
            // 套用标准 BM25 的对数逆文档频率公式
            double idf = Math.log(1.0 + (n - df[t] + 0.5) / (df[t] + 0.5));
            // 英文专有名词或带数字的编号（如 P1、20000、SLA）更精准，额外给 1.35 倍权重
            double boost = term.matches(".*[0-9].*") || term.matches("[a-z0-9]+") ? 1.35 : 1.0;
            // 翻译扩展出来的英文别名权重略低于用户亲口写的原词（0.85 倍）
            double aliasFactor = (t >= origCount) ? 0.85 : 1.0;
            // 综合算出这个词的最终权重
            double weightedIdf = idf * boost * aliasFactor;
            // 存进权重数组
            idfArr[t] = weightedIdf;
            // 如果是用户原词，累加进理论上限
            if (t < origCount) {
                // 累加理论最大权重
                maxTheoreticalOrig += weightedIdf;
            }
        }
        // 防止纯扩展词时理论上限为 0，保底设为 1.0
        double maxTheoretical = maxTheoreticalOrig > 1e-6 ? maxTheoreticalOrig : 1.0;

        // 记下全场最高的原始 BM25 分，后面用来统一折算到 0~1 分制
        double maxRawBm25 = 0.0;
        // 存放每块切片的原始 BM25 分
        double[] rawScores = new double[n];
        // 存放每块切片的关键词覆盖率
        double[] coverages = new double[n];
        // 存放每块切片命中的不同关键词个数
        int[] matchedCounts = new int[n];

        // 第二遍扫描：直接用紧凑的 tfMatrix 算出每块切片的精确 BM25 得分和覆盖率
        for (int i = 0; i < n; i++) {
            // 读取当前切片长度
            double docLen = docLengths[i];
            // 初始化当前切片的原始 BM25 得分
            double score = 0.0;
            // 记录命中了几个用户原问题词
            int origMatched = 0;
            // 记录命中了几个英文扩展别名
            int aliasMatched = 0;
            // 取出当前切片在矩阵里的词频行
            int[] row = tfMatrix[i];

            // 遍历所有词条累加 BM25 分数
            for (int t = 0; t < termCount; t++) {
                // 取出第 t 个词在这块切片里的词频
                int tf = row[t];
                // 只要词频大于 0 就套 BM25 公式算分
                if (tf > 0) {
                    // 分别统计命中的原词数和扩展别名数
                    if (t < origCount) {
                        // 命中一个原问题词
                        origMatched++;
                    } else {
                        // 命中一个双语扩展词
                        aliasMatched++;
                    }
                    // BM25 分子：tf * (k1 + 1)
                    double numerator = tf * (k1 + 1.0);
                    // BM25 分母：结合文档相对平均长度的比例做饱和缩放
                    double denominator = tf + k1 * (1.0 - b + b * (docLen / avgLen));
                    // 乘上词稀缺度权重并累加进总分
                    score += idfArr[t] * (numerator / denominator);
                }
            }
            // 保存当前切片的原始 BM25 分
            rawScores[i] = score;
            // 计算原问题词覆盖比例
            double origCov = origCount > 0 ? (double) origMatched / origCount : 0.0;
            // 计算英文扩展别名覆盖比例（中文问英文文档时最多命中 3 个别名即可接近满分 0.85）
            double aliasCov = aliasCount > 0 ? Math.min(1.0, (double) aliasMatched / Math.min(3, aliasCount)) * 0.85 : 0.0;
            // 取原词覆盖与双语别名覆盖里的较高者作为总覆盖率
            coverages[i] = Math.min(1.0, Math.max(origCov, aliasCov));
            // 记录一共命中的不同关键词总数
            matchedCounts[i] = origMatched + aliasMatched;
            // 刷新全场最高分
            if (score > maxRawBm25) {
                // 更新最高原始分
                maxRawBm25 = score;
            }
        }

        // 用全场最高分与理论标尺里的较大值当分母，避免垃圾切片被硬拉成 1.0 满分
        double normDenom = Math.max(maxRawBm25, maxTheoretical * 0.65);
        // 把所有切片的分数归一化到 0~1 并结合覆盖率做校准，最后封装入结果 Map
        for (int i = 0; i < n; i++) {
            // 取出第 i 块切片
            ChunkLexicalProjection chunk = corpus.get(i);
            // 除以标尺分母折算到 0~1
            double normalized = normDenom > 1e-6 ? Math.min(1.0, rawScores[i] / normDenom) : 0.0;
            // 结合关键词覆盖率微调分数：覆盖面越广的切片分数越实在
            double calibrated = normalized * (0.35 + 0.65 * Math.min(1.0, coverages[i] * 1.6));
            // 写入最终词法打分结果表
            results.put(chunk.id(), new LexicalResult(chunk, round4(calibrated), round4(coverages[i]), matchedCounts[i]));
        }

        // 返回全体切片的词法成绩单
        return results;
    }

    // 统计某个小词在大段文本里一共出现了几次（最多记到 12 次封顶防刷屏）
    private int countOccurrences(String haystack, String needle) {
        // 空词直接返回 0
        if (needle.isEmpty()) return 0;
        // 出现次数计数器
        int count = 0;
        // 查找游标起点
        int idx = 0;
        // 循环往后找下一个出现位置
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            // 命中一次计数加 1
            count++;
            // 游标跳过当前已匹配的词继续往后搜
            idx += needle.length();
            // 同一词出现 12 次就封顶，防止重复灌水文字影响评分
            if (count >= 12) break;
        }
        // 返回统计次数
        return count;
    }

    // 检查一个两字中文词的开头或结尾是不是粘上了“的、了、在”这类虚字
    private boolean containsBoundaryStopChar(String bi) {
        // 取第一个字
        char c0 = bi.charAt(0);
        // 取第二个字
        char c1 = bi.charAt(1);
        // 常见的中文语法助词和介词
        String particles = "的了吗呢啊在有和与及或为中把被让给向从到以这那";
        // 只要头尾任意一个字在虚字里就返回 true
        return particles.indexOf(c0) >= 0 || particles.indexOf(c1) >= 0;
    }

    // 保留 4 位小数的小工具
    private double round4(double v) {
        // 四舍五入到小数点后四位
        return Math.round(v * 10000.0) / 10000.0;
    }
}