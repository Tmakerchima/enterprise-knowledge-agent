package com.enterprise.knowledge.document.parser;

import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class MarkdownTextDocumentParser implements DocumentParser {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("md", "txt");
    }

    @Override
    public ParsedDocument parse(byte[] content, String fileName) {
        String text = new String(content, StandardCharsets.UTF_8).replace("\r\n", "\n");
        String[] lines = text.split("\n");

        List<ParsedSection> sections = new ArrayList<>();
        String currentHeading = fileName;
        StringBuilder buffer = new StringBuilder();
        int paragraphIndex = 0;
        int charCounter = 0;

        for (String line : lines) {
            String trimmed = line.trim();
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            if (headingMatcher.matches()) {
                if (!buffer.isEmpty()) {
                    String block = buffer.toString().trim();
                    if (!block.isEmpty()) {
                        charCounter += block.length();
                        int page = Math.max(1, (charCounter / 2500) + 1);
                        sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
                    }
                    buffer.setLength(0);
                }
                currentHeading = headingMatcher.group(2).trim();
                continue;
            }

            if (trimmed.isEmpty() || trimmed.equals("---")) {
                if (!buffer.isEmpty()) {
                    String block = buffer.toString().trim();
                    if (!block.isEmpty()) {
                        charCounter += block.length();
                        int page = Math.max(1, (charCounter / 2500) + 1);
                        sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
                    }
                    buffer.setLength(0);
                }
            } else {
                if (!buffer.isEmpty()) {
                    buffer.append("\n");
                }
                buffer.append(line);
            }
        }

        if (!buffer.isEmpty()) {
            String block = buffer.toString().trim();
            if (!block.isEmpty()) {
                charCounter += block.length();
                int page = Math.max(1, (charCounter / 2500) + 1);
                sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
            }
        }

        int totalPages = Math.max(1, (charCounter / 2500) + 1);
        return new ParsedDocument(totalPages, sections);
    }
}
