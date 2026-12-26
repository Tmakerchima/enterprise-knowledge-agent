package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;

import java.util.List;

public interface Reranker {

    record RankedCandidate(
            ChunkLexicalProjection chunk,
            double vectorScore,
            double keywordScore,
            double rrfScore,
            double termCoverage,
            int matchedTerms,
            double finalScore
    ) {}

    String name();

    List<RankedCandidate> rerank(String query, List<RankedCandidate> candidates);
}
