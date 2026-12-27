// 声明这个文件属于文档格式解析器模块
package com.enterprise.knowledge.document.parser;

// 引入解析结果盒子、输入输出异常和集合接口
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;

import java.io.IOException;
import java.util.Set;

// 文档拆字工人的统一岗位说明书（所有格式的解析器都要遵守这两个本领）
public interface DocumentParser {
    // 报出自己擅长拆解哪些文件后缀（比如 pdf、docx、md）
    Set<String> supportedExtensions();
    // 吃进文件原始字节，吐出带页码和章节结构的纯文本解析结果
    ParsedDocument parse(byte[] content, String fileName) throws IOException;
}
