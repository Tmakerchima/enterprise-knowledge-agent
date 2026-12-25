package com.enterprise.knowledge.ai;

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
public class LocalTestAiClient implements AiModelClient {

    public static final String REFUSAL_MESSAGE =
            "根据现有企业知识库资料，无法确认该问题。当前您有权访问的知识库文档中未包含足够且可验证的依据，建议联系相关部门核实或补充对应制度文档。";

    private static final int VECTOR_DIM = 384;
    private static final Pattern SOURCE_BLOCK_PATTERN = Pattern.compile(
            "\\[(\\d+)]\\s+来源：([^\\n]+)\\n([\\s\\S]*?)(?=\\n\\[\\d+]\\s+来源：|\\n===\\s*(?:END_SOURCES|TOOL_OUTPUT)\\s*===|$)"
    );
    private static final Pattern TOOL_OUTPUT_PATTERN = Pattern.compile(
            "===\\s*TOOL_OUTPUT\\s*===\\n([\\s\\S]*?)(?=\\n===\\s*END_TOOL_OUTPUT\\s*===|$)"
    );

    private final AiUsageService usageService;

    public LocalTestAiClient(AiUsageService usageService) {
        this.usageService = usageService;
    }

    @Override
    public String providerName() {
        return "local-test";
    }

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public String chatModelName() {
        return "local-test-extractive-v1";
    }

    @Override
    public String embeddingModelName() {
        return "local-test-ngram-hash-384d";
    }

    @Override
    public AiEmbeddingResponse embed(List<String> texts) {
        long start = System.currentTimeMillis();
        List<double[]> vectors = new ArrayList<>(texts.size());
        int totalTokens = 0;
        for (String text : texts) {
            vectors.add(computeEmbedding(text));
            totalTokens += usageService.estimateTokens(text);
        }
        return new AiEmbeddingResponse(
                vectors,
                providerName(),
                embeddingModelName(),
                new TokenUsage(totalTokens, 0, totalTokens, BigDecimal.ZERO),
                System.currentTimeMillis() - start
        );
    }

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        long start = System.currentTimeMillis();
        String answer = synthesizeGroundedAnswer(request);
        int promptTokens = request.messages().stream().mapToInt(m -> usageService.estimateTokens(m.content())).sum();
        int completionTokens = usageService.estimateTokens(answer);
        return new AiChatResponse(
                answer,
                providerName(),
                chatModelName(),
                new TokenUsage(promptTokens, completionTokens, promptTokens + completionTokens, BigDecimal.ZERO),
                System.currentTimeMillis() - start
        );
    }

    @Override
    public AiChatResponse streamChat(AiChatRequest request, Consumer<String> tokenConsumer) {
        AiChatResponse response = chat(request);
        String text = response.content();
        if (tokenConsumer != null && text != null && !text.isEmpty()) {
            int step = 12;
            for (int i = 0; i < text.length(); i += step) {
                int end = Math.min(text.length(), i + step);
                tokenConsumer.accept(text.substring(i, end));
            }
        }
        return response;
    }

    public double[] computeEmbedding(String rawText) {
        double[] vec = new double[VECTOR_DIM];
        if (rawText == null || rawText.isBlank()) {
            return vec;
        }
        String normalized = rawText.toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{Punct}\\s]+", " ")
                .trim();

        // Extract Latin/digit words and CJK sequences
        List<String> words = extractTokens(normalized);
        for (String token : words) {
            addHashedFeature(vec, "w:" + token, 2.0);
        }

        // Extract CJK character unigrams and bigrams for strong Chinese semantic overlap
        String cjkOnly = rawText.replaceAll("[^\\u4e00-\\u9fff]", "");
        for (int i = 0; i < cjkOnly.length(); i++) {
            String uni = cjkOnly.substring(i, i + 1);
            if (!isStopChar(uni)) {
                addHashedFeature(vec, "c1:" + uni, 0.8);
            }
            if (i + 1 < cjkOnly.length()) {
                String bi = cjkOnly.substring(i, i + 2);
                addHashedFeature(vec, "c2:" + bi, 2.4);
            }
            if (i + 2 < cjkOnly.length()) {
                String tri = cjkOnly.substring(i, i + 3);
                addHashedFeature(vec, "c3:" + tri, 1.8);
            }
        }

        return VectorMathUtils.normalize(vec);
    }

    private String synthesizeGroundedAnswer(AiChatRequest request) {
        String combinedContext = request.messages().stream()
                .map(AiMessage::content)
                .reduce("", (a, b) -> a + "\n" + b);

        // Extract tool output if any
        String toolOutput = null;
        Matcher toolMatcher = TOOL_OUTPUT_PATTERN.matcher(combinedContext);
        if (toolMatcher.find()) {
            toolOutput = toolMatcher.group(1).trim();
        }

        // Extract numbered RAG source chunks
        List<SourceBlock> sources = new ArrayList<>();
        Matcher matcher = SOURCE_BLOCK_PATTERN.matcher(combinedContext);
        while (matcher.find()) {
            int idx = Integer.parseInt(matcher.group(1));
            String header = matcher.group(2).trim();
            String body = matcher.group(3).trim();
            sources.add(new SourceBlock(idx, header, body));
        }

        if (!request.groundedEvidencePresent() && (toolOutput == null || toolOutput.isBlank())) {
            return REFUSAL_MESSAGE;
        }

        StringBuilder answer = new StringBuilder();
        if (toolOutput != null && !toolOutput.isBlank()) {
            answer.append(toolOutput);
            if (!sources.isEmpty()) {
                answer.append("\n\n**相关制度依据：**\n");
            }
        } else {
            answer.append("根据企业知识库检索结果，为您整理如下信息：\n\n");
        }

        if (!sources.isEmpty()) {
            Set<String> queryTerms = extractQueryKeyTerms(request.userQuery());
            int included = 0;
            for (SourceBlock src : sources) {
                if (included >= 4) {
                    break;
                }
                String focusedExtract = extractRelevantLines(src.body(), queryTerms, 10);
                if (focusedExtract.isBlank()) {
                    focusedExtract = truncate(src.body(), 600);
                }
                String safeHeader = wrapFileNamesInBackticks(src.header());
                answer.append("### [")
                        .append(src.index())
                        .append("] ")
                        .append(safeHeader)
                        .append("\n\n")
                        .append(focusedExtract)
                        .append("\n\n");
                included++;
            }
            answer.append("> 以上内容均严格基于已授权访问的企业知识库原文片段 [1]");
            if (included > 1) {
                answer.append("-[")
                        .append(included)
                        .append("]");
            }
            answer.append(" 汇总生成。");
        } else if (toolOutput == null || toolOutput.isBlank()) {
            return REFUSAL_MESSAGE;
        }

        return answer.toString().trim();
    }

    private String extractRelevantLines(String body, Set<String> queryTerms, int maxLines) {
        String[] rawLines = body.split("\\r?\\n");
        List<ScoredLine> scored = new ArrayList<>();
        boolean hasTable = false;
        for (int i = 0; i < rawLines.length; i++) {
            String line = rawLines[i].trim();
            if (line.isEmpty() || line.equals("---")) {
                continue;
            }
            boolean isTableLine = line.startsWith("|") && line.endsWith("|");
            if (isTableLine) {
                hasTable = true;
            }
            double score = 0.0;
            String lower = line.toLowerCase(Locale.ROOT);
            for (String term : queryTerms) {
                if (lower.contains(term)) {
                    score += term.length() >= 2 ? 2.0 : 0.6;
                }
            }
            // Boost policy tables / numeric standards lines
            if (isTableLine || line.matches(".*\\d+.*")) {
                score += 0.5;
            }
            scored.add(new ScoredLine(i, line, score));
        }

        // Select top scored indices
        Set<Integer> selectedOrders = new TreeSet<>();
        scored.stream()
                .sorted((a, b) -> {
                    int cmp = Double.compare(b.score(), a.score());
                    return cmp != 0 ? cmp : Integer.compare(a.order(), b.order());
                })
                .limit(maxLines)
                .forEach(sl -> selectedOrders.add(sl.order()));

        // If any Markdown table row was selected, include the complete table (header, separator, and all rows)
        if (hasTable) {
            boolean anyTableSelected = selectedOrders.stream()
                    .anyMatch(idx -> {
                        String l = rawLines[idx].trim();
                        return l.startsWith("|") && l.endsWith("|");
                    });
            if (anyTableSelected) {
                for (int i = 0; i < rawLines.length; i++) {
                    String l = rawLines[i].trim();
                    if (l.startsWith("|") && l.endsWith("|")) {
                        selectedOrders.add(i);
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int idx : selectedOrders) {
            String line = rawLines[idx].trim();
            if (line.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append("\n");
            sb.append(line);
        }
        return sb.toString();
    }

    private String wrapFileNamesInBackticks(String header) {
        if (header == null || header.isBlank()) {
            return "";
        }
        return header.replaceAll("(?<!`)([\\w.-]+\\.(?:md|pdf|docx|txt))(?!`)", "`$1`");
    }

    private Set<String> extractQueryKeyTerms(String query) {
        Set<String> terms = new LinkedHashSet<>();
        if (query == null || query.isBlank()) {
            return terms;
        }
        String lower = query.toLowerCase(Locale.ROOT);
        for (String w : extractTokens(lower)) {
            if (w.length() >= 2) {
                terms.add(w);
            }
        }
        String cjk = query.replaceAll("[^\\u4e00-\\u9fff]", "");
        for (int i = 0; i + 1 < cjk.length(); i++) {
            String bi = cjk.substring(i, i + 2);
            if (!isStopBigram(bi)) {
                terms.add(bi);
            }
        }
        return terms;
    }

    private List<String> extractTokens(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher m = Pattern.compile("[a-z0-9]+(?:[._-][a-z0-9]+)*").matcher(text);
        while (m.find()) {
            tokens.add(m.group());
        }
        return tokens;
    }

    private void addHashedFeature(double[] vec, String feature, double weight) {
        int hash = feature.hashCode();
        int idx = Math.floorMod(hash, VECTOR_DIM);
        double sign = ((hash & 1) == 0) ? 1.0 : -1.0;
        vec[idx] += sign * weight;
    }

    private boolean isStopChar(String ch) {
        return "的了吗呢啊是在有和与及或等为中上下对于把被让给向从到以这那我你他她它公公司司".contains(ch);
    }

    private boolean isStopBigram(String bi) {
        return Set.of("多少", "什么", "怎么", "哪些", "请问", "可以", "需要", "是否", "公司", "员工", "规定", "分别").contains(bi);
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private record SourceBlock(int index, String header, String body) {}
    private record ScoredLine(int order, String line, double score) {}
}
