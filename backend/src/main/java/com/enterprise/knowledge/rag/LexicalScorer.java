package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CJK + Latin BM25 / TF-IDF lexical scorer and concept-coverage analyzer.
 * Handles Chinese enterprise policy queries cleanly via overlapping CJK bigrams + alphanumeric tokens.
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
            DocumentChunk chunk,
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

        // Alphanumeric tokens (e.g., p1, p2, p3, sla, rca, ceo, 20000, 3000, 15, 24)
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
            // Strip leading/trailing function particles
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

    public Map<UUID, LexicalResult> scoreAll(String query, List<DocumentChunk> corpus) {
        Map<UUID, LexicalResult> results = new HashMap<>();
        if (corpus == null || corpus.isEmpty()) {
            return results;
        }
        List<String> queryTerms = extractDistinctiveTerms(query);
        if (queryTerms.isEmpty()) {
            for (DocumentChunk chunk : corpus) {
                results.put(chunk.getId(), new LexicalResult(chunk, 0.0, 0.0, 0));
            }
            return results;
        }

        int n = corpus.size();
        double avgLen = corpus.stream()
                .mapToInt(c -> c.getContent() == null ? 0 : c.getContent().length())
                .average()
                .orElse(300.0);
        if (avgLen < 1.0) avgLen = 1.0;

        // Precompute document frequencies across candidate chunks
        Map<String, Integer> df = new HashMap<>();
        List<String> normalizedDocs = new ArrayList<>(n);
        for (DocumentChunk chunk : corpus) {
            String searchable = ((chunk.getSectionTitle() == null ? "" : chunk.getSectionTitle() + " ")
                    + (chunk.getContent() == null ? "" : chunk.getContent()))
                    .toLowerCase(Locale.ROOT)
                    .replace(",", "");
            normalizedDocs.add(searchable);
            for (String term : queryTerms) {
                if (searchable.contains(term)) {
                    df.merge(term, 1, Integer::sum);
                }
            }
        }

        double k1 = 1.5;
        double b = 0.75;
        double maxTheoretical = 0.0;
        Map<String, Double> idfMap = new HashMap<>();
        for (String term : queryTerms) {
            int docFreq = df.getOrDefault(term, 0);
            double idf = Math.log(1.0 + (n - docFreq + 0.5) / (docFreq + 0.5));
            // Give numbers and domain acronyms extra discriminative weight
            double boost = term.matches(".*[0-9].*") || term.matches("[a-z0-9]+") ? 1.35 : 1.0;
            double weightedIdf = idf * boost;
            idfMap.put(term, weightedIdf);
            maxTheoretical += weightedIdf * (k1 + 1.0) / (k1 + 1.0); // saturates near 1.0 * idf when tf=1
        }
        if (maxTheoretical <= 1e-6) {
            maxTheoretical = 1.0;
        }

        double maxRawBm25 = 0.0;
        double[] rawScores = new double[n];
        double[] coverages = new double[n];
        int[] matchedCounts = new int[n];

        for (int i = 0; i < n; i++) {
            String docText = normalizedDocs.get(i);
            double docLen = Math.max(1.0, docText.length());
            double score = 0.0;
            int matched = 0;

            for (String term : queryTerms) {
                int tf = countOccurrences(docText, term);
                if (tf > 0) {
                    matched++;
                    double idf = idfMap.get(term);
                    double numerator = tf * (k1 + 1.0);
                    double denominator = tf + k1 * (1.0 - b + b * (docLen / avgLen));
                    score += idf * (numerator / denominator);
                }
            }
            rawScores[i] = score;
            coverages[i] = (double) matched / queryTerms.size();
            matchedCounts[i] = matched;
            if (score > maxRawBm25) {
                maxRawBm25 = score;
            }
        }

        // Normalize combining corpus-relative strength and absolute coverage so irrelevant queries don't normalize to 1.0!
        double normDenom = Math.max(maxRawBm25, maxTheoretical * 0.65);
        for (int i = 0; i < n; i++) {
            DocumentChunk chunk = corpus.get(i);
            double normalized = normDenom > 1e-6 ? Math.min(1.0, rawScores[i] / normDenom) : 0.0;
            // Dampen normalized score if very few query concepts matched
            double calibrated = normalized * (0.35 + 0.65 * Math.min(1.0, coverages[i] * 1.6));
            results.put(chunk.getId(), new LexicalResult(chunk, round4(calibrated), round4(coverages[i]), matchedCounts[i]));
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
            if (count >= 12) break; // cap TF saturation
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
