package com.enterprise.knowledge.document.parser;

import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class PdfDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("pdf");
    }

    @Override
    public ParsedDocument parse(byte[] content, String fileName) throws IOException {
        List<ParsedSection> sections = new ArrayList<>();
        try (PDDocument pdf = Loader.loadPDF(content)) {
            int pages = Math.max(1, pdf.getNumberOfPages());
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            int globalPara = 0;

            for (int page = 1; page <= pages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(pdf);
                if (pageText == null || pageText.isBlank()) {
                    continue;
                }
                String[] paragraphs = pageText.replace("\r\n", "\n").split("\\n\\s*\\n");
                String currentSection = "Page " + page;
                for (String rawPara : paragraphs) {
                    String cleaned = rawPara.trim();
                    if (cleaned.isEmpty()) {
                        continue;
                    }
                    // Detect likely section title line (short heading without trailing sentence punctuation)
                    String firstLine = cleaned.split("\\n", 2)[0].trim();
                    if (firstLine.length() <= 60 && firstLine.matches("^(第?[一二三四五六七八九十0-9]+[.、章条节].*|[0-9]+\\.[0-9]*\\s+.*)$")) {
                        currentSection = firstLine;
                    }
                    sections.add(new ParsedSection(page, currentSection, globalPara++, cleaned));
                }
            }
            return new ParsedDocument(pages, sections);
        }
    }
}
