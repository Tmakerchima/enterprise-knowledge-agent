package com.enterprise.knowledge.agent;

// 引入非法状态跃迁异常、任务实体、状态枚举和 Spring 组件注解
import com.enterprise.knowledge.common.exception.IllegalStateTransitionException;
import com.enterprise.knowledge.domain.entity.AgentRun;
import com.enterprise.knowledge.domain.enums.AgentRunState;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Strict finite state machine governing all AgentRun lifecycle transitions.
 * Any transition outside the explicit whitelist throws IllegalStateTransitionException.
 */
// 严格的智能体状态机列车长：画好了 10 个固定站点和唯一允许的换乘路线，谁敢违规跳站立刻拦下报错
@Component
public class AgentStateMachine {

    // 站站换乘白名单地图：记录每一个状态合法的“下一站”集合
    private static final Map<AgentRunState, Set<AgentRunState>> ALLOWED_TRANSITIONS = new EnumMap<>(AgentRunState.class);

    // 类加载时把 10 个状态的合法路线表一次性画死，绝不允许运行时乱改
    static {
        // 刚创建（CREATED）只能去“做计划（PLANNING）”或直接失败（FAILED）
        ALLOWED_TRANSITIONS.put(AgentRunState.CREATED, EnumSet.of(
                AgentRunState.PLANNING, AgentRunState.FAILED));
        // 做计划（PLANNING）后可以去验参、查库、直接组织语言、被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.PLANNING, EnumSet.of(
                AgentRunState.TOOL_VALIDATION, AgentRunState.RETRIEVING, AgentRunState.SYNTHESIZING,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 验参通过（TOOL_VALIDATION）后可以去查库、执行工具、等人工审批、被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.TOOL_VALIDATION, EnumSet.of(
                AgentRunState.RETRIEVING, AgentRunState.TOOL_EXECUTING, AgentRunState.AWAITING_APPROVAL,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 检索中（RETRIEVING）后可以去合成回答、再去验参调工具、被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.RETRIEVING, EnumSet.of(
                AgentRunState.SYNTHESIZING, AgentRunState.TOOL_VALIDATION,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 执行工具（TOOL_EXECUTING）后只能去合成回答、被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.TOOL_EXECUTING, EnumSet.of(
                AgentRunState.SYNTHESIZING, AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 等人工审批（AWAITING_APPROVAL）后：批了去执行工具，驳了去合成拒绝答复，也可被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.AWAITING_APPROVAL, EnumSet.of(
                AgentRunState.TOOL_EXECUTING, AgentRunState.SYNTHESIZING,
                AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 合成答案（SYNTHESIZING）后可以顺利完结（COMPLETED）、被中断或失败
        ALLOWED_TRANSITIONS.put(AgentRunState.SYNTHESIZING, EnumSet.of(
                AgentRunState.COMPLETED, AgentRunState.INTERRUPTED, AgentRunState.FAILED));
        // 被中断（INTERRUPTED）后可以从检查点恢复到计划、检索、工具、合成或转失败
        ALLOWED_TRANSITIONS.put(AgentRunState.INTERRUPTED, EnumSet.of(
                AgentRunState.PLANNING, AgentRunState.RETRIEVING, AgentRunState.TOOL_EXECUTING,
                AgentRunState.SYNTHESIZING, AgentRunState.FAILED));
        // 已完成（COMPLETED）是终点站，不能再跳去任何其他状态
        ALLOWED_TRANSITIONS.put(AgentRunState.COMPLETED, EnumSet.noneOf(AgentRunState.class));
        // 已失败（FAILED）也是终点站，不能再跳去任何其他状态
        ALLOWED_TRANSITIONS.put(AgentRunState.FAILED, EnumSet.noneOf(AgentRunState.class));
    }

    // 查路线图确认从 from 站跳到 to 站是不是合规的换乘
    public boolean isTransitionAllowed(AgentRunState from, AgentRunState to) {
        // 起点或终点为空一律不算合规
        if (from == null || to == null) {
            // 返回不允许
            return false;
        }
        // 在白名单里查 to 是否在 from 允许到达的下一站集合中
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    // 查看某个状态合法的下一站列表（返回只读副本防止外面篡改路线图）
    public Set<AgentRunState> allowedTargets(AgentRunState from) {
        // 返回不可变集合副本
        return Set.copyOf(ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()));
    }

    // 正式把一次智能体运行推进到目标状态：先检票再切状态，违规直接拉闸抛异常
    public AgentRunState transition(AgentRun run, AgentRunState targetState, String currentStep) {
        // 先记下切站前的当前状态
        AgentRunState current = run.getState();
        // 严格检票：如果路线图里没这条路，立刻抛出非法跃迁异常
        if (!isTransitionAllowed(current, targetState)) {
            // 拦截非法状态跳转
            throw new IllegalStateTransitionException(current, targetState);
        }
        // 记下上一个状态方便审计和断点恢复
        run.setPreviousState(current);
        // 正式切换到目标新状态
        run.setState(targetState);
        // 如果传了当前步骤说明文字，同步更新到任务记录上
        if (currentStep != null) {
            // 更新步骤名称
            run.setCurrentStep(currentStep);
        }
        // 一旦到达完成或失败这两个终点站，盖上结束时间戳
        if (targetState == AgentRunState.COMPLETED || targetState == AgentRunState.FAILED) {
            // 记下任务收尾时刻
            run.setCompletedAt(Instant.now());
        }
        // 返回跳转之前的旧状态，方便外层写步骤轨迹日志
        return current;
    }
}