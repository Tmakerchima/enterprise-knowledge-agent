// 这个文件放在领域枚举文件夹里，定义所有固定选项
package com.enterprise.knowledge.domain.enums;

// 智能体执行一次任务的全部阶段状态，就像一张任务进度地图
public enum AgentRunState {
    // 任务刚创建好，还没开始动
    CREATED,
    // AI 正在动脑筋规划接下来要走哪几步
    PLANNING,
    // 正在检查 AI 打算调用的工具和参数合不合规
    TOOL_VALIDATION,
    // 正在公司知识库里翻找相关资料
    RETRIEVING,
    // 正在真正运行选好的外部工具
    TOOL_EXECUTING,
    // 遇到敏感操作暂停下来，等人类管理员点同意或拒绝
    AWAITING_APPROVAL,
    // 资料都收集齐了，AI 正在组织最终回答
    SYNTHESIZING,
    // 整套流程顺顺利利完成啦
    COMPLETED,
    // 任务在半路被人工打断或主动中止了
    INTERRUPTED,
    // 执行过程中出了故障，任务失败结束
    FAILED
}
