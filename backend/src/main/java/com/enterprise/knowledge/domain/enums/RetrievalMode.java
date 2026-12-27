// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 知识库搜索模式，决定 AI 用哪种办法找资料
public enum RetrievalMode {
    // 混合模式：同时按“意思像”和“关键词匹配”一起找，最准确
    HYBRID,
    // 纯向量模式：只按语义相似度找意思接近的段落
    VECTOR,
    // 纯关键词模式：只按字面词语匹配来搜索
    KEYWORD
}
