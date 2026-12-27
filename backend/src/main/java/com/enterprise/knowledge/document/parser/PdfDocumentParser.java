// 声明这个文件属于文档格式解析器模块
package com.enterprise.knowledge.document.parser;

// 引入解析结果模型、Apache PDFBox 解析库和 Spring 组件注解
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

// PDF (.pdf) 专属拆字专家：一页一页精准抠出真实页码和文字，顺便猜测中英文章节标题
@Component
public class PdfDocumentParser implements DocumentParser {

    // 自我介绍：专门负责解析 .pdf 格式的文档
    @Override
    public Set<String> supportedExtensions() {
        // 返回支持的后缀集合
        return Set.of("pdf");
    }

    // 打开 PDF 电子书，逐页按排版顺序抽字，并把每页按空行分成自然段
    @Override
    public ParsedDocument parse(byte[] content, String fileName) throws IOException {
        // 准备装整本 PDF 拆出来的所有段落
        List<ParsedSection> sections = new ArrayList<>();
        // 用 PDFBox 加载内存里的 PDF 字节（try-with-resources 确保用完自动合上书释放内存）
        try (PDDocument pdf = Loader.loadPDF(content)) {
            // 读出 PDF 的真实总页数（保底至少 1 页）
            int pages = Math.max(1, pdf.getNumberOfPages());
            // 请出 PDF 文字剥离器
            PDFTextStripper stripper = new PDFTextStripper();
            // 开启按屏幕视觉位置排序，防止多栏或错乱排版读串行
            stripper.setSortByPosition(true);
            // 整本书的全局段落编号计数器
            int globalPara = 0;

            // 从第 1 页翻到最后一页，一页一页抽取文字
            for (int page = 1; page <= pages; page++) {
                // 让剥离器只读当前这一页（起始页 = 当前页）
                stripper.setStartPage(page);
                // 结束页也设为当前页
                stripper.setEndPage(page);
                // 抽出这一页的全部文字
                String pageText = stripper.getText(pdf);
                // 如果是空白页或纯图片扫描页，就跳过看下一页
                if (pageText == null || pageText.isBlank()) {
                    // 翻下一页
                    continue;
                }
                // 统一换行符后，按连续空行把这一页拆成多个自然段
                String[] paragraphs = pageText.replace("\r\n", "\n").split("\\n\\s*\\n");
                // 这一页的默认章节名先标为“Page 页码”
                String currentSection = "Page " + page;
                // 逐个清理并收录这一页里的自然段
                for (String rawPara : paragraphs) {
                    // 去掉这段话前后的多余空白
                    String cleaned = rawPara.trim();
                    // 空段跳过
                    if (cleaned.isEmpty()) {
                        // 看下一段
                        continue;
                    }
                    // Detect likely section title line (short heading without trailing sentence punctuation)
                    // 拿出这段的第一行，猜一猜它是不是像“第一章 xxx”或“1.2 xxx”这样的章节标题
                    String firstLine = cleaned.split("\\n", 2)[0].trim();
                    // 如果第一行不超过 60 字且长得像中英文编号标题，就把它升格为当前章节名
                    if (firstLine.length() <= 60 && firstLine.matches("^(第?[一二三四五六七八九十0-9]+[.、章条节].*|[0-9]+\\.[0-9]*\\s+.*)$")) {
                        // 更新当前章节标题，方便后续精准溯源展示
                        currentSection = firstLine;
                    }
                    // 把带真实页码、章节名和段落序号的文本块收进结果列表
                    sections.add(new ParsedSection(page, currentSection, globalPara++, cleaned));
                }
            }
            // 返回真实总页数和所有拆好的段落清单
            return new ParsedDocument(pages, sections);
        }
    }
}
