package com.enterprise.knowledge.rag;

// 引入轻量级知识切片视图和列表接口
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.List;

// 检索重排器接口：相当于“决赛复审裁判”，把初赛入围的资料再仔细打分排一次顺序
public interface Reranker {

    // 入围重排的候选切片成绩单：记录初赛各项得分、关键词覆盖率和最终复审总分
    record RankedCandidate(
            // 候选的知识切片元信息与正文
            ChunkLexicalProjection chunk,
            // 向量语义相似度初赛得分
            double vectorScore,
            // 关键词字面匹配初赛得分
            double keywordScore,
            // RRF 倒数排名融合得分
            double rrfScore,
            // 问题关键词在这块切片里的覆盖比例（0~1）
            double termCoverage,
            // 实际命中的不同关键词个数
            int matchedTerms,
            // 复审算出的最终综合排序得分
            double finalScore
    ) {}

    // 返回这个重排器的名字，方便写日志或排查策略
    String name();

    // 接收用户问题和初赛候选名单，重新打分并返回按最相关排好序的最终名单
    List<RankedCandidate> rerank(String query, List<RankedCandidate> candidates);
}