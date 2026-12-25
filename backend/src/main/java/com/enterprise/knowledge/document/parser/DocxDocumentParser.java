package com.enterprise.knowledge.document.parser;

import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class DocxDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("docx");
    }

    @Override
    public ParsedDocument parse(byte[] content, String fileName) throws IOException {
        List<ParsedSection> sections = new ArrayList<>();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(content))) {
            String currentHeading = fileName;
            int paragraphIndex = 0;
            int estimatedPage = 1;
            int charCounter = 0;

            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph para) {
                    String text = para.getText() == null ? "" : para.getText().trim();
                    if (text.isEmpty()) {
                        continue;
                    }
                    String style = para.getStyle();
                    if (style != null && (style.toLowerCase().contains("heading") || style.contains("标题"))) {
                        currentHeading = text;
                        continue;
                    }
                    charCounter += text.length();
                    estimatedPage = Math.max(1, (charCounter / 2200) + 1);
                    sections.add(new ParsedSection(estimatedPage, currentHeading, paragraphIndex++, text));
                } else if (element instanceof XWPFTable table) {
                    StringBuilder tableMd = new StringBuilder();
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = row.getTableCells().stream()
                                .map(c -> c.getText() == null ? "" : c.getText().trim().replace("\n", " "))
                                .toList();
                        tableMd.append("| ").append(String.join(" | ", cells)).append(" |\n");
                    }
                    String tableText = tableMd.toString().trim();
                    if (!tableText.isEmpty()) {
                        charCounter += tableText.length();
                        estimatedPage = Math.max(1, (charCounter / 2200) + 1);
                        sections.add(new ParsedSection(estimatedPage, currentHeading, paragraphIndex++, tableText));
                    }
                }
            }
            return new ParsedDocument(Math.max(1, estimatedPage), sections);
        }
    }
}
