package com.enterprise.knowledge.rag;

import com.enterprise.knowledge.domain.entity.DocumentChunk;

import java.util.List;

public interface Reranker {

    record RankedCandidate(
            DocumentChunk chunk,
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
