// 声明这个文件属于文档智能切块模块
package com.enterprise.knowledge.document.chunker;

// 引入 token 估算工具、系统配置和文档解析模型
import com.enterprise.knowledge.ai.AiUsageService;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedDocument;
import com.enterprise.knowledge.document.parser.ParserModels.ParsedSection;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Section-aware overlapping semantic text chunker preserving page numbers,
 * section headings, paragraph indices, and table/paragraph boundaries.
 */
// 智能文章切菜机：按章节和句子自然边界把长文档切成小块，块与块之间留一点重叠不断意
@Component
public class SemanticTextChunker {

    // 系统配置面板，用来读取每块切多长、重叠多少字
    private final AppProperties appProperties;
    // token 估算小帮手，用来估算每块知识大概占多少 token
    private final AiUsageService usageService;

    // 构造方法：注入配置面板和 token 估算服务
    public SemanticTextChunker(AppProperties appProperties, AiUsageService usageService) {
        // 保存系统配置
        this.appProperties = appProperties;
        // 保存用量估算服务
        this.usageService = usageService;
    }

    // 切好后的一块标准知识碎片（带着页码、章节名、段落号和估算字数）
    public record TextChunk(
            // 这是整份文档切出来的第几块（从 0 开始数）
            int chunkIndex,
            // 这块文字出自原文第几页
            int pageNumber,
            // 这块文字所属的章节小标题
            String sectionTitle,
            // 这块文字起始于第几个段落
            int paragraphIndex,
            // 最终拼好章节头的切片正文内容
            String content,
            // 估算的 token 数量
            int tokenEstimate
    ) {}

    // 主切块流程：把解析出来的章节段落列表，切成一个个大小均匀的知识块
    public List<TextChunk> chunk(ParsedDocument parsedDocument) {
        // 读出每块最大允许字数（至少保证 200 字，不能切得太碎）
        int maxChunkChars = Math.max(200, appProperties.getRag().getChunkSize());
        // 读出相邻两块的重叠字数（最少 40 字，最多不超过块大小的三分之一）
        int overlapChars = Math.min(maxChunkChars / 3, Math.max(40, appProperties.getRag().getChunkOverlap()));

        // 准备一个大篮子，专门装切好的每一块知识碎片
        List<TextChunk> chunks = new ArrayList<>();
        // 取出解析器拆出来的所有章节段落
        List<ParsedSection> sections = parsedDocument.sections();
        // 如果文档压根没内容，直接交个空篮子
        if (sections == null || sections.isEmpty()) {
            // 返回空列表
            return chunks;
        }

        // 准备一个正在攒文字的临时小碗，攒满一块就倒进篮子
        StringBuilder currentContent = new StringBuilder();
        // 记下当前碗里文字属于哪个章节
        String currentSection = sections.get(0).sectionTitle();
        // 记下当前碗里文字开始于第几页
        int currentPage = sections.get(0).pageNumber();
        // 记下当前碗里文字开始于第几个段落
        int currentStartPara = sections.get(0).paragraphIndex();
        // 切片流水号计数器，从 0 开始往上数
        int chunkIndex = 0;

        // 一段一段挨着往小碗里装文字
        for (ParsedSection section : sections) {
            // 检查这一段是不是换了新的章节标题
            boolean sectionChanged = !Objects.equals(currentSection, section.sectionTitle());
            // 取出这段文字并去掉首尾空白
            String piece = section.content().trim();
            // 如果是空段落就直接跳过
            if (piece.isEmpty()) {
                // 看下一段
                continue;
            }

            // Flush on section change if we already accumulated meaningful text
            // 情况一：换了新章节且碗里已经攒了上一章的字，先把上一章打包封存，不把两章混成一锅
            if (sectionChanged && !currentContent.isEmpty()) {
                // 把碗里的上一章内容封成一块放进篮子
                chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, currentContent.toString()));
                // 把小碗清空准备装新章节
                currentContent.setLength(0);
                // 更新为新章节的标题
                currentSection = section.sectionTitle();
                // 更新为新章节的页码
                currentPage = section.pageNumber();
                // 更新为新章节的起始段落号
                currentStartPara = section.paragraphIndex();
            }

            // If a single paragraph/block exceeds maxChunkChars, split cleanly with overlap
            // 情况二：这一单个段落实在太长，一块装不下，就先倒空碗，再把超长段单独切几刀
            if (piece.length() > maxChunkChars) {
                // 如果碗里之前还有剩字，先打包成一块放进篮子
                if (!currentContent.isEmpty()) {
                    // 打包已有内容
                    chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, currentContent.toString()));
                    // 清空小碗
                    currentContent.setLength(0);
                }
                // 把这个超长段落按句号和换行切成带重叠的几小段
                List<String> slices = splitLargeBlock(piece, maxChunkChars, overlapChars);
                // 把切出来的每一小段都做成正式知识块放进篮子
                for (String slice : slices) {
                    // 生成并加入知识块
                    chunks.add(buildChunk(chunkIndex++, section.pageNumber(), section.sectionTitle(), section.paragraphIndex(), slice));
                }
                // 更新章节、页码和段落指针
                currentSection = section.sectionTitle();
                // 更新页码
                currentPage = section.pageNumber();
                // 更新起始段落号
                currentStartPara = section.paragraphIndex();
                // 这段超长文处理完了，直接看下一段
                continue;
            }

            // If appending exceeds budget, flush and retain tail overlap within the same section
            // 情况三：碗里加上这段就要溢出来了，先把碗里的打成一块，再留一小段尾巴当下一块的开头
            if (!currentContent.isEmpty() && currentContent.length() + piece.length() + 2 > maxChunkChars) {
                // 取出碗里已经攒满的文字
                String flushed = currentContent.toString();
                // 封成一块放进篮子
                chunks.add(buildChunk(chunkIndex++, currentPage, currentSection, currentStartPara, flushed));

                // 从刚才这块末尾抠出一段尾巴，垫到下一块开头保持上下文连贯
                String overlapTail = extractOverlapTail(flushed, overlapChars);
                // 清空小碗
                currentContent.setLength(0);
                // 如果成功抠出了尾巴文字，就先放进新碗底
                if (!overlapTail.isEmpty()) {
                    // 铺上重叠尾巴并换行
                    currentContent.append(overlapTail).append("\n");
                }
                // 更新新块的起始页码
                currentPage = section.pageNumber();
                // 更新新块的起始段落号
                currentStartPara = section.paragraphIndex();
            }

            // 如果碗现在是空的，就记好新块的起点坐标；碗里已有字就先加空行隔开段落
            if (currentContent.isEmpty()) {
                // 记录章节名
                currentSection = section.sectionTitle();
                // 记录起始页码
                currentPage = section.pageNumber();
                // 记录起始段落号
                currentStartPara = section.paragraphIndex();
            // 碗里已经有文字时，补两个换行符让段落分明
            } else {
                // 段落之间加空行
                currentContent.append("\n\n");
            }
            // 把当前这一段文字放进碗里
            currentContent.append(piece);
        }

        // 循环结束后，如果碗底还剩最后一点文字，别忘了打包成最后一块
        if (!currentContent.isEmpty()) {
            // 把最后一块装进篮子
            chunks.add(buildChunk(chunkIndex, currentPage, currentSection, currentStartPara, currentContent.toString()));
        }

        // 把切好的整篮子知识块交回去
        return chunks;
    }

    // 给每一块正文戴上“【章节标题】”的小帽子，并顺手算好 token 估算数
    private TextChunk buildChunk(int chunkIndex, int pageNumber, String sectionTitle, int paragraphIndex, String rawBody) {
        // 去掉正文首尾多余空白
        String body = rawBody.trim();
        // 如果有章节标题且正文开头没写，就在最前面补上“【章节标题】”增强搜索命中率
        String enriched = (sectionTitle != null && !sectionTitle.isBlank() && !body.startsWith(sectionTitle))
                ? "【" + sectionTitle + "】\n" + body
                : body;
        // 估算加上章节帽后大约占多少个 token
        int tokens = usageService.estimateTokens(enriched);
        // 包装成标准的 TextChunk 对象返回
        return new TextChunk(chunkIndex, pageNumber, sectionTitle, paragraphIndex, enriched, tokens);
    }

    // 专门用来切超长段落：尽量在句号、问号或换行处下刀，并让前后两块稍微重叠
    private List<String> splitLargeBlock(String text, int maxChars, int overlapChars) {
        // 准备装切出来的所有小段
        List<String> parts = new ArrayList<>();
        // 记录当前这一刀从第几个字符开始切
        int start = 0;
        // 只要还没切到文章尾巴，就继续一刀刀往下切
        while (start < text.length()) {
            // 先按最大允许字数定一个初步落刀点
            int end = Math.min(text.length(), start + maxChars);
            // 如果还没到结尾，就往回找一个自然的句子结束点（句号/换行），避免把话腰斩
            if (end < text.length()) {
                // 从落刀点往前找最近的标点或换行符
                int breakPos = findNaturalBreak(text, start, end);
                // 只有自然断点在后半段才采纳，防止切出太短的碎片
                if (breakPos > start + maxChars / 2) {
                    // 把落刀点移到自然断句处
                    end = breakPos;
                }
            }
            // 截出这一小段并清理首尾空格
            String part = text.substring(start, end).trim();
            // 只要不是空白就装进结果列表
            if (!part.isEmpty()) {
                // 收集这一小段
                parts.add(part);
            }
            // 如果已经切到整段文字的尽头，就收刀结束
            if (end >= text.length()) {
                // 跳出循环
                break;
            }
            // 下一刀稍微往回退 overlapChars 个字，制造重叠缓冲（并保证至少前进 1 字防死循环）
            start = Math.max(start + 1, end - overlapChars);
        }
        // 返回切好的所有小段
        return parts;
    }

    // 从切点往回倒着找最近的换行符、句号、分号、叹号或问号，作为优雅下刀点
    private int findNaturalBreak(String text, int start, int end) {
        // 从 end - 1 倒着往前扫描到 start
        for (int i = end - 1; i > start; i--) {
            // 取出当前查看的字符
            char c = text.charAt(i);
            // 碰到换行或中英文断句标点，就决定在它后面下刀
            if (c == '\n' || c == '。' || c == '；' || c == '.' || c == '!' || c == '?' || c == '！' || c == '？') {
                // 返回标点后面的位置，把标点完整留给前一块
                return i + 1;
            }
        }
        // 实在找不到任何标点，就只好在原定位置硬切
        return end;
    }

    // 从上一块的尾巴里截取一小段文字，作为下一块开头的上下文衔接
    private String extractOverlapTail(String text, int overlapChars) {
        // 如果整块字数本来就不超过重叠长度，就整块都借给下一块
        if (text.length() <= overlapChars) {
            // 直接返回原文
            return text;
        }
        // 取出最后 overlapChars 个字符
        String tail = text.substring(text.length() - overlapChars);
        // 找找这段尾巴里有没有换行符，尽量从一整行的开头开始衔接更整齐
        int nl = tail.indexOf('\n');
        // 如果换行符后还剩至少 20 个字，就从换行后截；否则直接整段尾巴拿去用
        return (nl >= 0 && nl < tail.length() - 20) ? tail.substring(nl + 1).trim() : tail.trim();
    }
}
