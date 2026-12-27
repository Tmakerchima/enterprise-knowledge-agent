// 这个文件放在领域枚举文件夹里
package com.enterprise.knowledge.domain.enums;

// 聊天记录里说话人的身份角色
public enum MessageRole {
    // 人类用户发出的提问
    USER,
    // AI 助手回复的答案
    ASSISTANT,
    // 系统自动插入的提示或规则说明
    SYSTEM
}
