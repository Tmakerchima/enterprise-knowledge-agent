// 声明这个文件属于文档格式解析器模块
package com.enterprise.knowledge.document.parser;

// 引入异常、解析结果模型、Spring 组件注解和集合工具
import com.enterprise.knowledge.common.exception.DomainExceptions;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// 拆字调度总台：自动收集全站所有文档解析器，按文件后缀派活给对应的专家
@Component
public class DocumentParserRouter {

    // 派活花名册：按小写文件后缀（如 "pdf"）快速找到对应的解析专家
    private final Map<String, DocumentParser> parsersByExt = new HashMap<>();

    // 构造方法：Spring 会自动把所有实现了 DocumentParser 的专家排成队送进来登记
    public DocumentParserRouter(List<DocumentParser> parsers) {
        // 挨个问每位解析专家都会处理哪些后缀
        for (DocumentParser parser : parsers) {
            // 把他会的每一个后缀都登记到派活花名册里
            for (String ext : parser.supportedExtensions()) {
                // 统一转成小写作为键，防止大写 PDF 找不到人
                parsersByExt.put(ext.toLowerCase(Locale.ROOT), parser);
            }
        }
    }

    // 查花名册：判断某个文件后缀有没有对应的专家能处理
    public boolean isSupported(String extension) {
        // 只要后缀不为空且花名册里有登记，就返回 true
        return extension != null && parsersByExt.containsKey(extension.toLowerCase(Locale.ROOT));
    }

    // 列出目前系统支持解析的所有文件后缀集合
    public Set<String> supportedExtensions() {
        // 返回花名册里的全部后缀键名
        return parsersByExt.keySet();
    }

    // 按文件后缀精准派活给对应专家，让他把字节内容解析成结构化文本
    public ParsedDocument parse(String extension, byte[] bytes, String fileName) throws IOException {
        // 去花名册里查找负责这种后缀的专家
        DocumentParser parser = parsersByExt.get(extension.toLowerCase(Locale.ROOT));
        // 如果查无此人，说明这种文件类型目前还看不懂
        if (parser == null) {
            // 抛出 400 不支持文件类型错误，顺便列出允许的格式
            throw DomainExceptions.badRequest("UNSUPPORTED_FILE_TYPE",
                    "Unsupported file extension: ." + extension + ". Allowed: " + parsersByExt.keySet());
        }
        // 找到专家了，把文件字节交给他拆字并返回结果
        return parser.parse(bytes, fileName);
    }
}
