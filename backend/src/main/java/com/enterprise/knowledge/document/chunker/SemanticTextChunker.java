package com.enterprise.knowledge.document.chunker;

import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Section-aware overlapping semantic text chunker preserving page numbers,
 * section headings, paragraph indices, and table/paragraph boundaries.
 */
@Component
public class SemanticTextChunker {

    private final AppProperties appProperties;
    private final AiUsageService usageService;

    public SemanticTextChunker(AppProperties appProperties, AiUsageService usageService) {
        this.appProperties = appProperties;
        this.usageService = usageService;
    }

    public record TextChunk(
            int chunkIndex,
            int pageNumber,
            String sectionTitle,
            int paragraphIndex,
            String content,
            int tokenEstimate
    ) {}

    public List<TextChunk> chunk(ParsedDocument parsedDocument) {
        int maxChunkChars = Math.max(200, appProperties.getRag().getChunkSize());
        int overlapChars = Math.min(maxChunkChars / 3, Math.max(40, appProperties.getRag().getChunkOverlap()));

        List<TextChunk> chunks = new ArrayList<>();
        List<ParsedSection> sections = parsedDocument.sections();
        if (sections == null || sections.isEmpty()) {
            return chunks;
        }

        StringBuilder currentContent = new StringBuilder();
        String currentSection = sections.get(0).sectionTitle();
        int currentPage = sections.get(0).pageNumber();
        int currentStartPara = sections.get(0).paragraphIndex();
        int chunkIndex = 0;

        for (ParsedSection section : sections) {
            boolean sectionChanged = !Objects.equals(currentSection, section.sectionTitle());
            String piece = section.content().trim();
            if (piece.isEmpty()) {
                continue;
            }

            // Flush on section change if we already accumulated meaningful text
            if (sectionChanged && !currentContent.isEmpty()) {
                chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, currentContent.toString()));
                currentContent.setLength(0);
                currentSection = section.sectionTitle();
                currentPage = section.pageNumber();
                currentStartPara = section.paragraphIndex();
            }

            // If a single paragraph/block exceeds maxChunkChars, split cleanly with overlap
            if (piece.length() > maxChunkChars) {
                if (!currentContent.isEmpty()) {
                    chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, currentContent.toString()));
                    currentContent.setLength(0);
                }
                List<String> slices = splitLargeBlock(piece, maxChunkChars, overlapChars);
                for (String slice : slices) {
                    chunks.add(buildChunk(chunkIndex++, section.pageNumber(), section.sectionTitle(), section.paragraphIndex(), slice));
                }
                currentSection = section.sectionTitle();
                currentPage = section.pageNumber();
                currentStartPara = section.paragraphIndex();
                continue;
            }

            // If appending exceeds budget, flush and retain tail overlap within the same section
            if (!currentContent.isEmpty() && currentContent.length() + piece.length() + 2 > maxChunkChars) {
                String flushed = currentContent.toString();
                chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, flushed));

                String overlapTail = extractOverlapTail(flushed, overlapChars);
                currentContent.setLength(0);
                if (!overlapTail.isEmpty()) {
                    currentContent.append(overlapTail).append("\n");
                }
                currentPage = section.pageNumber();
                currentStartPara = section.paragraphIndex();
            }

            if (currentContent.isEmpty()) {
                currentSection = section.sectionTitle();
                currentPage = section.pageNumber();
                currentStartPara = section.paragraphIndex();
            } else {
                currentContent.append("\n\n");
            }
            currentContent.append(piece);
        }

        if (!currentContent.isEmpty()) {
            chunks.add(buildChunk(chunkIndex, currentPage, currentSection, currentStartPara, currentContent.toString()));
        }

        return chunks;
    }

    private TextChunk buildChunk(int chunkIndex, int pageNumber, String sectionTitle, int paragraphIndex, String rawBody) {
        String body = rawBody.trim();
        String enriched = (sectionTitle != null && !sectionTitle.isBlank() && !body.startsWith(sectionTitle))
                ? "【" + sectionTitle + "】\n" + body
                : body;
        int tokens = usageService.estimateTokens(enriched);
        return new TextChunk(chunkIndex, pageNumber, sectionTitle, paragraphIndex, enriched, tokens);
    }

    private List<String> splitLargeBlock(String text, int maxChars, int overlapChars) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + maxChars);
            if (end < text.length()) {
                int breakPos = findNaturalBreak(text, start, end);
                if (breakPos > start + maxChars / 2) {
                    end = breakPos;
                }
            }
            String part = text.substring(start, end).trim();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            if (end >= text.length()) {
                break;
            }
            start = Math.max(start + 1, end - overlapChars);
        }
        return parts;
    }

    private int findNaturalBreak(String text, int start, int end) {
        for (int i = end - 1; i > start; i--) {
            char c = text.charAt(i);
            if (c == '\n' || c == '。' || c == '；' || c == '.' || c == '!' || c == '?' || c == '！' || c == '？') {
                return i + 1;
            }
        }
        return end;
    }

    private String extractOverlapTail(String text, int overlapChars) {
        if (text.length() <= overlapChars) {
            return text;
        }
        String tail = text.substring(text.length() - overlapChars);
        int nl = tail.indexOf('\n');
        return (nl >= 0 && nl < tail.length() - 20) ? tail.substring(nl + 1).trim() : tail.trim();
    }
}
