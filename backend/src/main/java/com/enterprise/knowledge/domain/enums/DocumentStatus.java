// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 上传文档的处理流水线状态，从刚上传到能被 AI 搜到
public enum DocumentStatus {
    // 文档刚传上来，正排队等着处理
    PENDING,
    // 正在把 PDF 或 Word 里的文字提取出来
    PARSING,
    // 正在把长文章切成一小段一小段方便检索
    CHUNKING,
    // 正在把每段文字转成 AI 能理解的向量数字
    EMBEDDING,
    // 全部加工完成，AI 已经可以随时搜到这份文档了
    READY,
    // 处理中途出错，这份文档暂时不能用
    FAILED
}
