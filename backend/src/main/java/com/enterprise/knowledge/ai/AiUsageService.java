package com.enterprise.knowledge.ai;

// 导入 Token 账单、配置、用量表实体和数据库仓库工具箱
import com.enterprise.knowledge.ai.dto.AiDtos.TokenUsage;
import com.enterprise.knowledge.config.AppProperties;
import com.enterprise.knowledge.domain.entity.ApiUsageLog;
import com.enterprise.knowledge.repository.ApiUsageLogRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

// AI 用量记账管家：负责估算字数、算花费并记进数据库账本
@Service
public class AiUsageService {

    // 用来把用量账单存进数据库的仓库
    private final ApiUsageLogRepository apiUsageLogRepository;
    // 存放每千字单价的系统配置
    private final AppProperties appProperties;

    // 构造方法：把数据库仓库和价格表传进来
    public AiUsageService(ApiUsageLogRepository apiUsageLogRepository, AppProperties appProperties) {
        // 保存用量仓库
        this.apiUsageLogRepository = apiUsageLogRepository;
        // 保存价格配置
        this.appProperties = appProperties;
    }

    // 估算一次聊天一共花了多少美元（提问费 + 回答费）
    public BigDecimal estimateChatCost(int promptTokens, int completionTokens) {
        // 算出提问部分的费用：千字单价 × 提问字数 ÷ 1000
        BigDecimal promptCost = appProperties.getAi().getPromptCostPer1k()
                .multiply(BigDecimal.valueOf(promptTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        // 算出 AI 回答部分的费用：千字单价 × 回答字数 ÷ 1000
        BigDecimal completionCost = appProperties.getAi().getCompletionCostPer1k()
                .multiply(BigDecimal.valueOf(completionTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        // 把两笔费用加起来得到总价
        return promptCost.add(completionCost);
    }

    // 估算一次文字转向量花了多少美元
    public BigDecimal estimateEmbeddingCost(int promptTokens) {
        // 按每千字向量单价精确计算到小数点后 6 位
        return appProperties.getAi().getEmbeddingCostPer1k()
                .multiply(BigDecimal.valueOf(promptTokens))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
    }

    // 粗略估算一段中英文混合文字大约等于多少个 Token
    public int estimateTokens(String text) {
        // 如果是空的就直接算 0 个 Token
        if (text == null || text.isBlank()) {
            // 返回 0
            return 0;
        }
        // 准备统计汉字数量
        int cjkCount = 0;
        // 准备统计英文和符号字符数量
        int otherChars = 0;
        // 一个字一个字遍历整段文本
        for (int i = 0; i < text.length(); i++) {
            // 取出当前这个字符
            char c = text.charAt(i);
            // 如果是汉字就给汉字计数器加 1
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                // 汉字算约 1 个 Token
                cjkCount++;
            } else {
                // 非汉字记入其他字符计数器
                otherChars++;
            }
        }
        // 按“1 个汉字≈1 Token，4 个英文字符≈1 Token”汇总，至少返回 1
        return Math.max(1, cjkCount + (otherChars / 4));
    }

    // 把这一次调用 AI 的耗时、Token 和费用正式记到数据库账本里
    public void recordUsage(UUID workspaceId,
                            UUID userId,
                            UUID runId,
                            String operation,
                            String provider,
                            String modelName,
                            TokenUsage usage,
                            long latencyMs,
                            boolean success,
                            String errorCode) {
        // 如果不知道属于哪家公司，就不记账防止外键报错
        if (workspaceId == null) {
            // 直接跳过保存
            return;
        }
        // 新建一条用量日志记录
        ApiUsageLog log = new ApiUsageLog();
        // 填上所属公司工作区编号
        log.setWorkspaceId(workspaceId);
        // 填上发起调用的用户编号
        log.setUserId(userId);
        // 填上关联的 Agent 运行编号
        log.setRunId(runId);
        // 填上操作类型（如 CHAT_ASK、EMBEDDING）
        log.setOperation(operation);
        // 填上 AI 厂商名
        log.setProvider(provider);
        // 填上具体模型名
        log.setModelName(modelName);
        // 填上提问消耗的 Token 数
        log.setPromptTokens(usage != null ? usage.promptTokens() : 0);
        // 填上回答消耗的 Token 数
        log.setCompletionTokens(usage != null ? usage.completionTokens() : 0);
        // 填上总共消耗的 Token 数
        log.setTotalTokens(usage != null ? usage.totalTokens() : 0);
        // 填上估算美元费用，没有就记 0
        log.setEstimatedCostUsd(usage != null && usage.estimatedCostUsd() != null
                ? usage.estimatedCostUsd() : BigDecimal.ZERO);
        // 填上这次请求花了多少毫秒
        log.setLatencyMs(latencyMs);
        // 填上调用是否成功
        log.setSuccess(success);
        // 如果失败了填上错误码
        log.setErrorCode(errorCode);
        // 把这条消费流水永久存入数据库
        apiUsageLogRepository.save(log);
    }
}
