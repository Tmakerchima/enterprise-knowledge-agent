package com.enterprise.knowledge.document.parser;

import java.util.List;

public final class ParserModels {
    private ParserModels() {}

    public record ParsedSection(
            int pageNumber,
            String sectionTitle,
            int paragraphIndex,
            String content
    ) {}

    public record ParsedDocument(
            int pageCount,
            List<ParsedSection> sections
    ) {}
}
