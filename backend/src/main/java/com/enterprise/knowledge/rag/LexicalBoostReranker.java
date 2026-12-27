package com.enterprise.knowledge.rag;

// 引入 Spring 组件注解和常用集合与语言环境类
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pluggable lexical, section-heading, and document-title reranker that refines fused RRF
 * candidates by rewarding heading/company alignment and query concept coverage.
 */
// 词法与标题加权重排器：像决赛复审裁判一样，给章节标题和文档名更贴合问题的候选资料加分提排名
@Component
public class LexicalBoostReranker implements Reranker {

    // 用来从提问里抽取出有辨识度关键词的词法评分器
    private final LexicalScorer lexicalScorer;

    // 构造函数：注入词法评分工具
    public LexicalBoostReranker(LexicalScorer lexicalScorer) {
        // 保存词法评分器引用
        this.lexicalScorer = lexicalScorer;
    }

    // 报出这个重排器的代号名
    @Override
    public String name() {
        // 返回词法加权重排器名称
        return "lexical-boost-reranker";
    }

    // 对初赛通过 RRF 融合出来的候选资料逐条复审打分，再按总分高低重新排队
    @Override
    public List<RankedCandidate> rerank(String query, List<RankedCandidate> candidates) {
        // 没有候选资料就直接返回空表
        if (candidates == null || candidates.isEmpty()) {
            // 返回空列表
            return List.of();
        }
        // 先从用户问题里提取出最核心、最有区分度的关键词列表
        List<String> queryTerms = lexicalScorer.extractDistinctiveTerms(query);
        // 准备一个新列表装重新打完分的候选切片
        List<RankedCandidate> reranked = new ArrayList<>(candidates.size());

        // 逐条给候选切片计算最终复审总分
        for (RankedCandidate c : candidates) {
            // 标题加分项，初始为 0
            double headingBoost = 0.0;
            // 只有提炼出了有效关键词时才计算标题贴合奖励
            if (!queryTerms.isEmpty()) {
                // 取出这条切片所在的小节标题
                String heading = c.chunk().sectionTitle();
                // 如果小节标题不为空，数一数里面藏了几个问题关键词
                if (heading != null && !heading.isBlank()) {
                    // 转成小写做不区分大小写的包含检查
                    String lowerHeading = heading.toLowerCase(Locale.ROOT);
                    // 统计命中的关键词个数
                    long headingMatches = queryTerms.stream().filter(lowerHeading::contains).count();
                    // 每命中 1 个词奖 0.04 分，小节标题最多奖 0.12 分
                    headingBoost += Math.min(0.12, headingMatches * 0.04);
                }
                // 取出这条切片所属的整篇文档标题（常含公司名和制度名）
                String docTitle = c.chunk().documentTitle();
                // 文档标题不为空时也检查关键词贴合度
                if (docTitle != null && !docTitle.isBlank()) {
                    // 转小写做匹配
                    String lowerTitle = docTitle.toLowerCase(Locale.ROOT);
                    // 统计文档标题命中的关键词个数
                    long titleMatches = queryTerms.stream().filter(lowerTitle::contains).count();
                    // 每命中 1 个词奖 0.03 分，文档标题最多奖 0.08 分
                    headingBoost += Math.min(0.08, titleMatches * 0.03);
                }
                // 小节标题 + 文档标题总加分封顶 0.15 分，防止喧宾夺主
                headingBoost = Math.min(0.15, headingBoost);
            }

            // 按 45% 向量相似度 + 45% 关键词匹配 + 10% 关键词覆盖率 + 标题加分，算出综合分
            double blended = (0.45 * Math.max(0.0, c.vectorScore()))
                    + (0.45 * Math.max(0.0, c.keywordScore()))
                    + (0.10 * Math.min(1.0, c.termCoverage()))
                    + headingBoost;

            // 防答非所问惩罚：如果问题关键词挺多（>=3 个）但这块切片一个关键词也没沾边，打 3.5 折降权
            if (queryTerms.size() >= 3 && c.matchedTerms() == 0) {
                // 大幅压低零命中跑题片段的分数
                blended *= 0.35;
            } else if (queryTerms.size() >= 4 && c.termCoverage() < 0.16) {
                // 长问题里覆盖率太低（不到 16%）也打 5.5 折降温
                blended *= 0.55;
            }

            // 把最终分封顶在 1.0 并保留 4 位小数，看起来更整洁
            double finalScore = Math.min(1.0, Math.round(blended * 10000.0) / 10000.0);
            // 生成带最新 finalScore 的候选记录放进结果列表
            reranked.add(new RankedCandidate(
                    c.chunk(),
                    c.vectorScore(),
                    c.keywordScore(),
                    c.rrfScore(),
                    c.termCoverage(),
                    c.matchedTerms(),
                    finalScore
            ));
        }

        // 把重排后的所有候选按 finalScore 从高到低排队（同分时看 RRF 融合分决胜负）
        reranked.sort((a, b) -> {
            // 先比最终复审分倒序
            int cmp = Double.compare(b.finalScore(), a.finalScore());
            // 分数一样时用 RRF 融合分打破平局
            return cmp != 0 ? cmp : Double.compare(b.rrfScore(), a.rrfScore());
        });
        // 返回排好名次的决赛榜单
        return reranked;
    }
}