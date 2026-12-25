package com.enterprise.knowledge.document.parser;

import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class DocumentParserRouter {

    private final Map<String, DocumentParser> parsersByExt = new HashMap<>();

    public DocumentParserRouter(List<DocumentParser> parsers) {
        for (DocumentParser parser : parsers) {
            for (String ext : parser.supportedExtensions()) {
                parsersByExt.put(ext.toLowerCase(Locale.ROOT), parser);
            }
        }
    }

    public boolean isSupported(String extension) {
        return extension != null && parsersByExt.containsKey(extension.toLowerCase(Locale.ROOT));
    }

    public Set<String> supportedExtensions() {
        return parsersByExt.keySet();
    }

    public ParsedDocument parse(String extension, byte[] bytes, String fileName) throws IOException {
        DocumentParser parser = parsersByExt.get(extension.toLowerCase(Locale.ROOT));
        if (parser == null) {
            throw DomainExceptions.badRequest("UNSUPPORTED_FILE_TYPE",
                    "Unsupported file extension: ." + extension + ". Allowed: " + parsersByExt.keySet());
        }
        return parser.parse(bytes, fileName);
    }
}
