// 这个文件放在公共异常文件夹里
package com.enterprise.knowledge.common.exception;

// 引入智能体运行状态枚举和 HTTP 状态码
import com.enterprise.knowledge.domain.enums.AgentRunState;
import org.springframework.http.HttpStatus;

// 状态跳步异常：当 AI 任务试图从一个状态跳到不允许的状态时抛出它
public class IllegalStateTransitionException extends ApiException {
    // 跳转前的旧状态
    private final AgentRunState fromState;
    // 试图跳过去的新状态
    private final AgentRunState toState;

    // 构造方法：记录从哪个状态跳到哪个状态犯了规
    public IllegalStateTransitionException(AgentRunState fromState, AgentRunState toState) {
        // 交给父类 ApiException，标记成 409 状态冲突并拼好报错说明
        super(
                HttpStatus.CONFLICT,
                "INVALID_STATE_TRANSITION",
                "Invalid agent state transition from " + fromState + " to " + toState
        );
        // 保存跳转前的旧状态
        this.fromState = fromState;
        // 保存试图跳转的新状态
        this.toState = toState;
    }

    // 获取跳转前的旧状态
    public AgentRunState getFromState() {
        // 返回旧状态
        return fromState;
    }

    // 获取试图跳往的新状态
    public AgentRunState getToState() {
        // 返回目标状态
        return toState;
    }
}
