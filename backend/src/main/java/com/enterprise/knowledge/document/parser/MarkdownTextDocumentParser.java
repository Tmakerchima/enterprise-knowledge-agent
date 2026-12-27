// 声明这个文件属于文档格式解析器模块
package com.enterprise.knowledge.document.parser;

// 引入解析结果模型、Spring 组件注解、字符编码和正则表达式工具
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Markdown (.md) 与纯文本 (.txt) 拆字专家：自动识别 # 标题并按空行切分自然段
@Component
public class MarkdownTextDocumentParser implements DocumentParser {

    // 用来识别“# 一级标题”到“###### 六级标题”的正则表达式放大镜
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");

    // 自我介绍：专门负责解析 .md 和 .txt 两种纯文本格式
    @Override
    public Set<String> supportedExtensions() {
        // 返回支持的后缀集合
        return Set.of("md", "txt");
    }

    // 把文本字节一行行扫描，按 # 标题和空行拆成带章节帽的段落清单
    @Override
    public ParsedDocument parse(byte[] content, String fileName) {
        // 用 UTF-8 解码成字符串，并把 Windows 换行符 \r\n 统一成 \n
        String text = new String(content, StandardCharsets.UTF_8).replace("\r\n", "\n");
        // 按换行符拆成一行一行的文字数组
        String[] lines = text.split("\n");

        // 准备装切分出来的所有段落
        List<ParsedSection> sections = new ArrayList<>();
        // 初始章节标题先用文件名顶上
        String currentHeading = fileName;
        // 临时草稿纸，用来把属于同一自然段的连续几行拼在一起
        StringBuilder buffer = new StringBuilder();
        // 段落编号计数器
        int paragraphIndex = 0;
        // 累计字数计数器，用来估算虚拟页码
        int charCounter = 0;

        // 从第一行到最后一行逐行阅读
        for (String line : lines) {
            // 去掉这行前后的空白用来判断是不是标题或空行
            String trimmed = line.trim();
            // 用放大镜检查这行是不是 Markdown 的“# 标题”
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            // 如果命中了标题行，先把草稿纸里攒的上一节文字交卷，再换新章节标题
            if (headingMatcher.matches()) {
                // 如果草稿纸上还有没交卷的上一节内容
                if (!buffer.isEmpty()) {
                    // 拿到清理好的段落文字
                    String block = buffer.toString().trim();
                    // 只要不是空白就正式收录
                    if (!block.isEmpty()) {
                        // 累加字数
                        charCounter += block.length();
                        // 每 2500 字估算为一页
                        int page = Math.max(1, (charCounter / 2500) + 1);
                        // 记下页码、旧章节名、段落号和正文
                        sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
                    }
                    // 擦干净草稿纸准备写新一节
                    buffer.setLength(0);
                }
                // 提取 # 号后面的纯标题文字，设为新的当前章节名
                currentHeading = headingMatcher.group(2).trim();
                // 处理完标题行，直接看下一行
                continue;
            }

            // 如果碰到空行或者 Markdown 分隔线“---”，说明一个自然段结束了
            if (trimmed.isEmpty() || trimmed.equals("---")) {
                // 把草稿纸里攒好的这一自然段收进清单
                if (!buffer.isEmpty()) {
                    // 清理首尾空白
                    String block = buffer.toString().trim();
                    // 非空才收录
                    if (!block.isEmpty()) {
                        // 累加字数
                        charCounter += block.length();
                        // 估算所在页码
                        int page = Math.max(1, (charCounter / 2500) + 1);
                        // 存入段落清单
                        sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
                    }
                    // 清空草稿纸准备接下一段
                    buffer.setLength(0);
                }
            // 普通正文行：继续抄写到草稿纸里
            } else {
                // 如果草稿纸里已经有上一行了，先补一个换行符
                if (!buffer.isEmpty()) {
                    // 添加换行保持原有行结构（如列表和表格）
                    buffer.append("\n");
                }
                // 把这一行原样抄到草稿纸上
                buffer.append(line);
            }
        }

        // 读到文件最后一行后，如果草稿纸上还剩最后一段，别忘了也收进清单
        if (!buffer.isEmpty()) {
            // 清理首尾空白
            String block = buffer.toString().trim();
            // 非空就收录
            if (!block.isEmpty()) {
                // 累加字数
                charCounter += block.length();
                // 估算页码
                int page = Math.max(1, (charCounter / 2500) + 1);
                // 收录最后一段
                sections.add(new ParsedSection(page, currentHeading, paragraphIndex++, block));
            }
        }

        // 算出整篇文章估算出来的总页数（最少 1 页）
        int totalPages = Math.max(1, (charCounter / 2500) + 1);
        // 打包返回总页数和所有结构化段落
        return new ParsedDocument(totalPages, sections);
    }
}
