package com.enterprise.knowledge.rag;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pluggable lexical, section-heading, and document-title reranker that refines fused RRF
 * candidates by rewarding heading/company alignment and query concept coverage.
 */
@Component
public class LexicalBoostReranker implements Reranker {

    private final LexicalScorer lexicalScorer;

    public LexicalBoostReranker(LexicalScorer lexicalScorer) {
        this.lexicalScorer = lexicalScorer;
    }

    @Override
    public String name() {
        return "lexical-boost-reranker";
    }

    @Override
    public List<RankedCandidate> rerank(String query, List<RankedCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<String> queryTerms = lexicalScorer.extractDistinctiveTerms(query);
        List<RankedCandidate> reranked = new ArrayList<>(candidates.size());

        for (RankedCandidate c : candidates) {
            double headingBoost = 0.0;
            if (!queryTerms.isEmpty()) {
                String heading = c.chunk().sectionTitle();
                if (heading != null && !heading.isBlank()) {
                    String lowerHeading = heading.toLowerCase(Locale.ROOT);
                    long headingMatches = queryTerms.stream().filter(lowerHeading::contains).count();
                    headingBoost += Math.min(0.12, headingMatches * 0.04);
                }
                String docTitle = c.chunk().documentTitle();
                if (docTitle != null && !docTitle.isBlank()) {
                    String lowerTitle = docTitle.toLowerCase(Locale.ROOT);
                    long titleMatches = queryTerms.stream().filter(lowerTitle::contains).count();
                    headingBoost += Math.min(0.08, titleMatches * 0.03);
                }
                headingBoost = Math.min(0.15, headingBoost);
            }

            // Combine semantic vector similarity, calibrated BM25 lexical score, coverage, and heading alignment
            double blended = (0.45 * Math.max(0.0, c.vectorScore()))
                    + (0.45 * Math.max(0.0, c.keywordScore()))
                    + (0.10 * Math.min(1.0, c.termCoverage()))
                    + headingBoost;

            // Penalize chunks that match almost no distinctive terms when query has >= 3 distinctive terms
            if (queryTerms.size() >= 3 && c.matchedTerms() == 0) {
                blended *= 0.35;
            } else if (queryTerms.size() >= 4 && c.termCoverage() < 0.16) {
                blended *= 0.55;
            }

            double finalScore = Math.min(1.0, Math.round(blended * 10000.0) / 10000.0);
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

        reranked.sort((a, b) -> {
            int cmp = Double.compare(b.finalScore(), a.finalScore());
            return cmp != 0 ? cmp : Double.compare(b.rrfScore(), a.rrfScore());
        });
        return reranked;
    }
}
