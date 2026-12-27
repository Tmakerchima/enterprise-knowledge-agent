// 声明这个文件属于文档格式解析器模块
package com.enterprise.knowledge.document.parser;

// 引入解析结果模型、Apache POI Word 读取库和 Spring 组件注解
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// Word (.docx) 专属拆字专家：既能读正文段落，还能把 Word 表格转成整齐的 Markdown 表格
@Component
public class DocxDocumentParser implements DocumentParser {

    // 自我介绍：专门负责解析 .docx 格式的 Word 文档
    @Override
    public Set<String> supportedExtensions() {
        // 返回支持的后缀集合
        return Set.of("docx");
    }

    // 打开 Word 文件字节流，逐个读取段落和表格并估算页码
    @Override
    public ParsedDocument parse(byte[] content, String fileName) throws IOException {
        // 准备一个清单，按先后顺序装拆出来的每一段文字
        List<ParsedSection> sections = new ArrayList<>();
        // 把字节包装成内存流交给 Apache POI 打开（try-with-resources 确保用完自动关闭）
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(content))) {
            // 默认先拿文件名当初始章节名，碰到真正的 Word 标题再换
            String currentHeading = fileName;
            // 段落编号计数器，从 0 开始数
            int paragraphIndex = 0;
            // 估算的当前页码（Word 没有固定页码，靠字数粗略推算）
            int estimatedPage = 1;
            // 累计读过的总字数，用来推算大概翻到了第几页
            int charCounter = 0;

            // 按文档从上到下的原始排版顺序，挨个检查每个元素（段落或表格）
            for (IBodyElement element : doc.getBodyElements()) {
                // 如果这个元素是普通文字段落
                if (element instanceof XWPFParagraph para) {
                    // 取出这段话的文字并去掉前后空白
                    String text = para.getText() == null ? "" : para.getText().trim();
                    // 空行直接跳过不占地方
                    if (text.isEmpty()) {
                        // 看下一个元素
                        continue;
                    }
                    // 读取这段文字在 Word 里套用的样式名称（比如 Heading1、标题1）
                    String style = para.getStyle();
                    // 如果样式带“heading”或“标题”，说明它是个章节小标题，记下来给后面的段落当帽子
                    if (style != null && (style.toLowerCase().contains("heading") || style.contains("标题"))) {
                        // 切换当前章节标题
                        currentHeading = text;
                        // 标题本身不单独当正文块，继续看下一段
                        continue;
                    }
                    // 把这段文字长度加进总字数
                    charCounter += text.length();
                    // 大约每 2200 字算翻了一页
                    estimatedPage = Math.max(1, (charCounter / 2200) + 1);
                    // 把带页码、章节名和段落号的正文放进清单
                    sections.add(new ParsedSection(estimatedPage, currentHeading, paragraphIndex++, text));
                // 如果这个元素是一张 Word 表格
                } else if (element instanceof XWPFTable table) {
                    // 准备把整张表格拼成 AI 最容易读懂的 Markdown 竖线表格格式
                    StringBuilder tableMd = new StringBuilder();
                    // 一行一行读取表格里的每一行
                    for (XWPFTableRow row : table.getRows()) {
                        // 把这一行每个格子的文字清理干净，把格子内换行替换成空格
                        List<String> cells = row.getTableCells().stream()
                                .map(c -> c.getText() == null ? "" : c.getText().trim().replace("\n", " "))
                                .toList();
                        // 用“| 格子1 | 格子2 |”的格式拼出一整行
                        tableMd.append("| ").append(String.join(" | ", cells)).append(" |\n");
                    }
                    // 拿到拼好的整张表格文字并去首尾空白
                    String tableText = tableMd.toString().trim();
                    // 只要不是空表，就把它作为一块完整内容存进清单
                    if (!tableText.isEmpty()) {
                        // 累加表格字数
                        charCounter += tableText.length();
                        // 重新估算所在页码
                        estimatedPage = Math.max(1, (charCounter / 2200) + 1);
                        // 整张表格作为一个段落块存下来，保留完整行列关系
                        sections.add(new ParsedSection(estimatedPage, currentHeading, paragraphIndex++, tableText));
                    }
                }
            }
            // 返回估算的总页数和全部解析好的段落清单
            return new ParsedDocument(Math.max(1, estimatedPage), sections);
        }
    }
}
