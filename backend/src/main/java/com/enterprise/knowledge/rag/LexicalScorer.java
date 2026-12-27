package com.enterprise.knowledge.rag;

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
@Component
public class LexicalScorer {

    private static final Pattern ALNUM_TOKEN = Pattern.compile("[a-z0-9]+(?:[._-][a-z0-9]+)*");
    private static final Pattern CJK_SEQ = Pattern.compile("[\\u4e00-\\u9fff]+");

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "what", "how", "are", "was", "were",
            "公司", "企业", "员工", "制度", "政策", "规定", "管理", "多少", "什么", "怎么", "怎样", "哪些",
            "分别", "可以", "需要", "是否", "请问", "必须", "应该", "有什么", "有哪些", "有区别", "区别",
            "以及", "或者", "关于", "其中", "属于", "如何", "星辰", "智联", "科技", "有限", "我们", "你们",
            "标准", "要求", "条件", "超过", "以上", "以下", "之内", "以内", "多少天", "多少钱", "哪几天",
            "一天", "几天", "多久", "是谁", "由谁", "如何填", "怎么填", "是什么"
    );

    public record LexicalResult(
            ChunkLexicalProjection chunk,
            double bm25Normalized,
            double termCoverage,
            int matchedDistinctTerms
    ) {}

    public List<String> extractDistinctiveTerms(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> terms = new LinkedHashSet<>();

        // Alphanumeric tokens (e.g., p1, p2, p3, sla, rca, ceo, gitlab, google, basecamp, netflix, 20000)
        Matcher alnum = ALNUM_TOKEN.matcher(lower);
        while (alnum.find()) {
            String tok = alnum.group().replace(",", "");
            if (!STOP_WORDS.contains(tok) && (tok.length() >= 2 || tok.matches("[0-9]+"))) {
                terms.add(tok);
            }
        }

        // CJK bigrams from contiguous Chinese segments
        Matcher cjk = CJK_SEQ.matcher(text);
        while (cjk.find()) {
            String seg = cjk.group();
            String cleaned = seg.replaceAll("^[的了吗呢啊是在有和与及或为中把被让给向从到这那]+|[的了吗呢啊是在有和与及或为中把被让给向从到这那]+$", "");
            if (cleaned.length() < 2) {
                continue;
            }
            for (int i = 0; i + 1 < cleaned.length(); i++) {
                String bi = cleaned.substring(i, i + 2);
                if (!STOP_WORDS.contains(bi) && !containsBoundaryStopChar(bi)) {
                    terms.add(bi);
                }
            }
        }
        return new ArrayList<>(terms);
    }

    public Map<UUID, LexicalResult> scoreAll(String query, List<ChunkLexicalProjection> corpus) {
        return scoreAll(query, List.of(), corpus);
    }

    public Map<UUID, LexicalResult> scoreAll(String query, List<String> expandedAliasTerms, List<ChunkLexicalProjection> corpus) {
        Map<UUID, LexicalResult> results = new HashMap<>(corpus == null ? 0 : (int) (corpus.size() / 0.75f) + 1);
        if (corpus == null || corpus.isEmpty()) {
            return results;
        }
        List<String> originalTerms = extractDistinctiveTerms(query);
        LinkedHashSet<String> mergedTerms = new LinkedHashSet<>(originalTerms);
        List<String> cleanAliases = new ArrayList<>();
        if (expandedAliasTerms != null) {
            for (String alias : expandedAliasTerms) {
                if (alias != null && !alias.isBlank()) {
                    String norm = alias.trim().toLowerCase(Locale.ROOT);
                    if (!mergedTerms.contains(norm)) {
                        mergedTerms.add(norm);
                        cleanAliases.add(norm);
                    }
                }
            }
        }
        List<String> allTerms = new ArrayList<>(mergedTerms);
        int origCount = originalTerms.size();
        int aliasCount = cleanAliases.size();

        if (allTerms.isEmpty()) {
            for (ChunkLexicalProjection chunk : corpus) {
                results.put(chunk.id(), new LexicalResult(chunk, 0.0, 0.0, 0));
            }
            return results;
        }

        int n = corpus.size();
        int termCount = allTerms.size();
        int[] df = new int[termCount];
        int[][] tfMatrix = new int[n][termCount];
        int[] docLengths = new int[n];
        long totalLen = 0L;

        // Pass 1: single-pass TF & DF extraction (temporary lowercased text is immediately GC-eligible!)
        for (int i = 0; i < n; i++) {
            ChunkLexicalProjection chunk = corpus.get(i);
            String searchable = ((chunk.sectionTitle() == null ? "" : chunk.sectionTitle() + " ")
                    + (chunk.content() == null ? "" : chunk.content()))
                    .toLowerCase(Locale.ROOT)
                    .replace(",", "");
            int len = Math.max(1, searchable.length());
            docLengths[i] = len;
            totalLen += chunk.content() == null ? 0 : chunk.content().length();

            for (int t = 0; t < termCount; t++) {
                int tf = countOccurrences(searchable, allTerms.get(t));
                if (tf > 0) {
                    tfMatrix[i][t] = tf;
                    df[t]++;
                }
            }
        }

        double avgLen = Math.max(1.0, (double) totalLen / n);
        double k1 = 1.5;
        double b = 0.75;
        double maxTheoreticalOrig = 0.0;
        double[] idfArr = new double[termCount];

        for (int t = 0; t < termCount; t++) {
            String term = allTerms.get(t);
            double idf = Math.log(1.0 + (n - df[t] + 0.5) / (df[t] + 0.5));
            double boost = term.matches(".*[0-9].*") || term.matches("[a-z0-9]+") ? 1.35 : 1.0;
            // Expanded English aliases carry slightly softer weight than explicit original terms
            double aliasFactor = (t >= origCount) ? 0.85 : 1.0;
            double weightedIdf = idf * boost * aliasFactor;
            idfArr[t] = weightedIdf;
            if (t < origCount) {
                maxTheoreticalOrig += weightedIdf;
            }
        }
        double maxTheoretical = maxTheoreticalOrig > 1e-6 ? maxTheoreticalOrig : 1.0;

        double maxRawBm25 = 0.0;
        double[] rawScores = new double[n];
        double[] coverages = new double[n];
        int[] matchedCounts = new int[n];

        // Pass 2: compute exact BM25 from compact tfMatrix
        for (int i = 0; i < n; i++) {
            double docLen = docLengths[i];
            double score = 0.0;
            int origMatched = 0;
            int aliasMatched = 0;
            int[] row = tfMatrix[i];

            for (int t = 0; t < termCount; t++) {
                int tf = row[t];
                if (tf > 0) {
                    if (t < origCount) {
                        origMatched++;
                    } else {
                        aliasMatched++;
                    }
                    double numerator = tf * (k1 + 1.0);
                    double denominator = tf + k1 * (1.0 - b + b * (docLen / avgLen));
                    score += idfArr[t] * (numerator / denominator);
                }
            }
            rawScores[i] = score;
            double origCov = origCount > 0 ? (double) origMatched / origCount : 0.0;
            double aliasCov = aliasCount > 0 ? Math.min(1.0, (double) aliasMatched / Math.min(3, aliasCount)) * 0.85 : 0.0;
            coverages[i] = Math.min(1.0, Math.max(origCov, aliasCov));
            matchedCounts[i] = origMatched + aliasMatched;
            if (score > maxRawBm25) {
                maxRawBm25 = score;
            }
        }

        double normDenom = Math.max(maxRawBm25, maxTheoretical * 0.65);
        for (int i = 0; i < n; i++) {
            ChunkLexicalProjection chunk = corpus.get(i);
            double normalized = normDenom > 1e-6 ? Math.min(1.0, rawScores[i] / normDenom) : 0.0;
            double calibrated = normalized * (0.35 + 0.65 * Math.min(1.0, coverages[i] * 1.6));
            results.put(chunk.id(), new LexicalResult(chunk, round4(calibrated), round4(coverages[i]), matchedCounts[i]));
        }

        return results;
    }

    private int countOccurrences(String haystack, String needle) {
        if (needle.isEmpty()) return 0;
        int count = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
            if (count >= 12) break;
        }
        return count;
    }

    private boolean containsBoundaryStopChar(String bi) {
        char c0 = bi.charAt(0);
        char c1 = bi.charAt(1);
        String particles = "的了吗呢啊在有和与及或为中把被让给向从到以这那";
        return particles.indexOf(c0) >= 0 || particles.indexOf(c1) >= 0;
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
