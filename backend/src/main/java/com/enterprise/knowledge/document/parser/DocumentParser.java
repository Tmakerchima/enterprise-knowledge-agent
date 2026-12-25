package com.enterprise.knowledge.document.parser;

import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;

import java.io.IOException;
import java.util.Set;

public interface DocumentParser {
    Set<String> supportedExtensions();
    ParsedDocument parse(byte[] content, String fileName) throws IOException;
}
