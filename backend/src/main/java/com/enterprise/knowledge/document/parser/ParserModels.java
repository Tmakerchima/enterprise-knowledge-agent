// 声明这个文件存放文档解析器输出的通用数据模型
package com.enterprise.knowledge.document.parser;

// 引入列表接口
import java.util.List;

// 装解析结果的标准化托盘（不管 PDF、Word 还是 Markdown，拆完都装进这两种盒子里）
public final class ParserModels {
    // 私有构造方法：禁止外部实例化这个纯模型容器
    private ParserModels() {}

    // 解析出来的单个自然段（带着页码、章节名和段落序号坐标）
    public record ParsedSection(
            // 这段话出自第几页
            int pageNumber,
            // 这段话归属的章节小标题
            String sectionTitle,
            // 这是全篇的第几个段落（从 0 开始）
            int paragraphIndex,
            // 这段话的纯文本正文
            String content
    ) {}

    // 整份文档解析后的成品包裹（总页数 + 按顺序排好的全部段落）
    public record ParsedDocument(
            // 文档总页数（Word 和文本类为估算页数）
            int pageCount,
            // 从头到尾拆出来的所有结构化段落列表
            List<ParsedSection> sections
    ) {}
}
