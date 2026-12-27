// 引入 Pinia 状态管家、Vue 响应式盒子、智能体/聊天/会话接口、类型定义、冷启动工具和幂等键工具
import { defineStore } from 'pinia'
import { ref } from 'vue'
import { agentApi, chatApi, conversationsApi } from '@/api/endpoints'
import type {
  AgentRunDetail,
  AgentRunState,
  AgentStepTrace,
  ApprovalRequest,
  ChatAskResponse,
  ChatMessage,
  Citation,
  Conversation,
  RetrievalMode,
  ThinkingStep
} from '@/types/api'
import {
  COLD_START_MAX_AUTH_RETRIES,
  COLD_START_RETRY_DELAY_MS,
  isTransientColdStartError
} from '@/utils/coldStart'
import { generateIdempotencyKey } from '@/utils/format'

// 超过 3.5 秒还没收到云端首个流式字节时，自动切换为“唤醒云端演示服务”提示
export const CHAT_COLD_START_HINT_MS = 3500

// 把历史数据库里保存的 AgentStepTrace 列表翻译成简洁易懂的中文思考步骤清单
export function buildStepsFromTraces(traces?: AgentStepTrace[]): ThinkingStep[] {
  // 没有历史轨迹就直接返回空数组
  if (!traces || traces.length === 0) return []
  // 逐条把技术轨迹转成人话步骤对象
  return traces.map((trace, idx) => {
    // 提取步骤名和目标状态，方便决定中文标题
    const stepName = trace.stepName || ''
    const toState = trace.toState as AgentRunState | undefined
    // 按步骤类型匹配清晰的中文标题（先精确匹配多轮追问改写，避免落入通用规划分支）
    let title = stepName || `执行步骤 ${trace.stepOrder ?? idx + 1}`
    if (stepName === 'rewrite_query') {
      // 多轮追问结合上文补全完整检索句
      title = '结合上文补全追问'
    } else if (stepName === 'plan_execution' || toState === 'PLANNING') {
      // 意图规划站
      title = '完成意图规划'
    } else if (stepName === 'validate_tool_arguments' || toState === 'TOOL_VALIDATION') {
      // 工具参数安检站
      title = '工具参数安检通过'
    } else if (stepName === 'execute_rag_search' || toState === 'RETRIEVING') {
      // 企业知识库混合检索站
      title = '知识库检索完成'
    } else if (stepName === 'execute_tool' || toState === 'TOOL_EXECUTING') {
      // 确定性业务工具执行站
      title = '工具执行完成'
    } else if (stepName === 'await_human_approval' || toState === 'AWAITING_APPROVAL') {
      // 敏感操作人工审批站
      title = '已暂停并等待管理员审批'
    } else if (stepName === 'synthesize_answer' || toState === 'SYNTHESIZING' || toState === 'COMPLETED') {
      // 大模型综合组织答复站
      title = '回答生成完成'
    }

    // 整理一句简短易懂的细节说明（优先展示报错、追问改写结果或工具名称）
    let detail: string | undefined
    if (trace.errorMessage) {
      // 出错时把错误原因附在步骤下方
      detail = trace.errorMessage
    } else if (stepName === 'rewrite_query' && trace.outputJson) {
      // 从改写结果 JSON 里取出补全后的独立检索句，方便回看历史追问
      try {
        const parsed = JSON.parse(trace.outputJson) as { effectiveQuery?: unknown }
        if (typeof parsed.effectiveQuery === 'string' && parsed.effectiveQuery.trim()) {
          detail = `改写为独立检索句：「${parsed.effectiveQuery.trim()}」`
        }
      } catch {
        // 解析失败时安静回退，不影响正常显示
      }
    } else if (trace.toolName) {
      // 调用了工具就展示工具名字
      detail = `使用工具 ${trace.toolName}`
    } else if (trace.fromState && trace.toState) {
      // 普通状态流转展示起止站点
      detail = `${trace.fromState} → ${trace.toState}`
    }

    // 判断这一步最终是失败还是成功
    const failed = Boolean(trace.errorMessage) || trace.status?.toUpperCase() === 'FAILED'
    // 返回标准化的思考步骤对象
    return {
      id: trace.id || `${stepName || 'trace'}-${trace.stepOrder ?? idx}`,
      state: toState,
      title,
      detail,
      status: failed ? 'failed' : 'done',
      toolName: trace.toolName ?? null,
      durationMs: trace.latencyMs ?? null
    }
  })
}

// 把后端步骤状态字符串安全归一化成前端支持的三种值
function normalizeStepStatus(raw: unknown): 'running' | 'done' | 'failed' {
  // 统一转成小写方便比对
  const s = typeof raw === 'string' ? raw.toLowerCase() : ''
  // 失败状态统一标红
  if (s === 'failed' || s === 'error') return 'failed'
  // 进行中状态显示转圈动画
  if (s === 'running' || s === 'in_progress') return 'running'
  // 其余情况视为已完成
  return 'done'
}

// 等待指定毫秒数的轻量异步延时工具（用于冷启动自动重试间隔）
function waitMs(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

// 定义“AI 聊天大管家”仓库：管理所有会话、流式打字回复、实时思考步骤、原文引用和人工审批
export const useChatStore = defineStore('chat', () => {
  // 左侧列表里保存的历史聊天会话清单
  const conversations = ref<Conversation[]>([])
  // 会话列表是否正在加载中
  const conversationsLoading = ref(false)
  // 当前正在聊的那段会话编号（新对话时为 null）
  const activeConversationId = ref<string | null>(null)
  // 当前聊天窗口里显示的所有问答消息气泡
  const messages = ref<ChatMessage[]>([])
  // 切换历史会话时消息是否正在加载中
  const messagesLoading = ref(false)

  // AI 是否正在实时流式吐字中
  const streaming = ref(false)
  // 正在运行的智能体任务编号（用来中途按停止或拉轨迹）
  const activeRunId = ref<string | null>(null)
  // 智能体此刻停在状态机的哪一站（比如检索中、生成中）
  const currentState = ref<AgentRunState | null>(null)
  // 状态栏展示的实时进度提示文字
  const currentStepMessage = ref<string | null>(null)
  // 用户选定的知识检索方式，默认用“混合检索”双保险
  const retrievalMode = ref<RetrievalMode>('HYBRID')
  // 每次回答最多从知识库挑出几条资料，默认 5 条
  const topK = ref(5)
  // 全球管理员可选的限定检索公司编号（空字符串表示查全部公司）
  const selectedWorkspaceId = ref<string>('')

  // 右侧证据抽屉当前展示的原文引用列表
  const activeCitations = ref<Citation[]>([])
  // 右侧轨迹抽屉当前展示的状态机每一步记录
  const activeTraceSteps = ref<AgentStepTrace[]>([])
  // 右侧面板顶部展示的运行指标（耗时、Token、费用、状态）
  const activeRunMeta = ref<{
    runId?: string | null
    latencyMs?: number | null
    totalTokens?: number | null
    estimatedCostUsd?: number | null
    state?: AgentRunState | null
  }>({})
  // 当前被点亮高亮的引用编号（比如点了正文里的 [2]）
  const selectedCitationIndex = ref<number | null>(null)
  // 右侧“引用与轨迹”抽屉目前是打开还是收起
  const rightPanelOpen = ref(true)
  // 右侧抽屉当前切在“原文引用”还是“执行轨迹”标签页
  const rightPanelTab = ref<'citations' | 'trace'>('citations')

  // 保存当前流式请求的“刹车手柄”，用户点停止时立刻切断连接
  let abortController: AbortController | null = null

  // 从后端拉取当前用户的全部历史会话列表
  async function fetchConversations() {
    // 打开会话列表加载状态
    conversationsLoading.value = true
    // 调用会话列表接口
    try {
      // 更新左侧会话列表
      conversations.value = await conversationsApi.list()
      // 返回最新会话列表
      return conversations.value
    } finally {
      // 关闭加载状态
      conversationsLoading.value = false
    }
  }

  // 开启一段全新的空白对话：先刹停正在吐字的流，再把画布清空
  function startNewChat() {
    // 如果上一条还在吐字，先切断流连接
    abortActiveStream()
    // 清除当前会话编号
    activeConversationId.value = null
    // 清空消息气泡列表
    messages.value = []
    // 清空当前运行任务状态
    activeRunId.value = null
    currentState.value = null
    currentStepMessage.value = null
    // 清空右侧引用和轨迹面板数据
    activeCitations.value = []
    activeTraceSteps.value = []
    activeRunMeta.value = {}
    selectedCitationIndex.value = null
  }

  // 点开某段历史会话：拉出里面的全部消息，并把最后一条 AI 回复的证据和轨迹展出来
  async function selectConversation(conversationId: string) {
    // 切会话前先停掉可能还在跑的旧流
    abortActiveStream()
    // 记住当前选中的会话编号
    activeConversationId.value = conversationId
    // 显示消息区加载中
    messagesLoading.value = true
    // 取消之前点亮的引用角标
    selectedCitationIndex.value = null
    // 拉取这段会话的完整历史记录
    try {
      // 拿到会话标题和历史消息数组
      const detail = await conversationsApi.getDetail(conversationId)
      // 铺到聊天画布上
      messages.value = detail.messages || []
      // 从后往前找到最后一条 AI 回答，默认在右侧展示它的引用和轨迹
      const lastAssistant = [...messages.value].reverse().find((m) => m.role === 'ASSISTANT')
      // 如果找到 AI 回答就加载它的证据详情，否则清空右侧面板
      if (lastAssistant) {
        // 把这条回答的引用和指标放到右侧
        inspectMessage(lastAssistant)
        // 如果它绑定了运行任务，顺手把完整的状态机步骤也补全回来
        if (lastAssistant.agentRunId) {
          // 后台静默补拉详细轨迹
          void hydrateRunTrace(lastAssistant.agentRunId, lastAssistant.id)
        }
      } else {
        // 这段会话里还没 AI 回复，清空右侧面板
        activeCitations.value = []
        activeTraceSteps.value = []
        activeRunMeta.value = {}
      }
    } finally {
      // 关闭消息加载动画
      messagesLoading.value = false
    }
  }

  // 给某段历史会话改一个更好记的标题
  async function renameConversation(conversationId: string, title: string) {
    // 去掉标题首尾多余空格
    const trimmed = title.trim()
    // 空标题就不发请求
    if (!trimmed) return
    // 通知后端保存新标题
    const updated = await conversationsApi.rename(conversationId, trimmed)
    // 在本地列表里找到它并原地刷新标题
    const idx = conversations.value.findIndex((c) => c.id === conversationId)
    // 找到就更新该项
    if (idx >= 0) {
      // 写回最新会话对象
      conversations.value[idx] = updated
    }
  }

  // 删除某段历史会话；如果删的正好是当前打开的对话，就顺手切回新对话
  async function deleteConversation(conversationId: string) {
    // 通知后端永久删除该会话
    await conversationsApi.remove(conversationId)
    // 从左侧列表里移除这条记录
    conversations.value = conversations.value.filter((c) => c.id !== conversationId)
    // 如果删掉了正在看的那段对话，就把中间画布重置为空白新对话
    if (activeConversationId.value === conversationId) {
      // 回到空白新对话状态
      startNewChat()
    }
  }

  // 选中某一条 AI 回答，把它的原文引用、状态轨迹和花销指标同步到右侧检查面板
  function inspectMessage(message: ChatMessage) {
    // 展示这条消息附带的原文引用
    activeCitations.value = message.citations || []
    // 展示这条消息已有的执行步骤
    activeTraceSteps.value = message.stepTraces || []
    // 展示这条消息的耗时、Token 和费用概览
    activeRunMeta.value = {
      runId: message.agentRunId,
      latencyMs: message.latencyMs,
      totalTokens: message.usage?.totalTokens ?? null,
      estimatedCostUsd: message.usage?.estimatedCostUsd ?? null,
      state: message.agentState
    }
    // 如果消息还没拉回详细步骤轨迹，就悄悄找后端补一份
    if (message.agentRunId && (!message.stepTraces || message.stepTraces.length === 0)) {
      // 异步补全运行轨迹
      void hydrateRunTrace(message.agentRunId, message.id)
    }
  }

  // 用户点正文里的 [1]、[2] 小按钮时：切到对应消息的证据、点亮该条、并自动打开右侧引用抽屉
  function focusCitation(index: number, message?: ChatMessage) {
    // 如果传了所属消息，先让右侧切换到这条消息的引用列表
    if (message) {
      // 同步消息上下文
      inspectMessage(message)
    }
    // 记下要点亮滚动到的引用序号
    selectedCitationIndex.value = index
    // 展开右侧面板
    rightPanelOpen.value = true
    // 切到“原文引用”标签页
    rightPanelTab.value = 'citations'
  }

  // 按运行编号去后端拉取完整的智能体步骤轨迹和指标，填回到对应气泡里
  async function hydrateRunTrace(runId: string, messageId?: string) {
    // 尝试查询运行详情，失败时不影响正常看聊天文字
    try {
      // 拉取完整运行档案
      const run = await agentApi.getRun(runId)
      // 把轨迹、状态和费用同步到消息气泡和右侧面板
      applyRunDetailToState(run, messageId)
    } catch {
      // 轨迹拉取失败不是致命问题，静默跳过即可
    }
  }

  // 把后端返回的智能体运行详情合并更新到对应的消息气泡和右侧轨迹面板
  function applyRunDetailToState(run: AgentRunDetail, messageId?: string) {
    // 优先按消息编号找目标气泡，没传就按运行编号反查
    const target = messageId
      ? messages.value.find((m) => m.id === messageId)
      : messages.value.find((m) => m.agentRunId === run.id)

    // 找到目标气泡后，把最新状态、轨迹、审批单和费用统统填进去
    if (target) {
      // 同步状态机当前状态
      target.agentState = run.state
      // 有轨迹步骤就补上，且历史消息如果没有实时步骤则自动翻译成中文思考步骤
      if (run.stepTraces && run.stepTraces.length > 0) {
        // 保存原始技术轨迹
        target.stepTraces = run.stepTraces
        // 历史消息未经过实时流推送时，用轨迹生成清晰的中文思考步骤时间线
        if (!target.thinkingSteps || target.thinkingSteps.length === 0) {
          target.thinkingSteps = buildStepsFromTraces(run.stepTraces)
        }
      }
      // 同步挂起或更新后的审批单
      if (run.pendingApproval !== undefined) target.pendingApproval = run.pendingApproval
      // 同步是否有证据支撑（防幻觉标记）
      if (run.grounded !== undefined && run.grounded !== null) target.grounded = run.grounded
      // 如果后端有最终答复且气泡还空着或已经跑完，就更新正文
      if (run.finalAnswer && (!target.content || run.state === 'COMPLETED')) {
        // 写入最终答复
        target.content = run.finalAnswer
      }
      // 同步总耗时
      if (run.latencyMs != null) target.latencyMs = run.latencyMs
      // 同步 Token 用量
      if (run.usage) target.usage = run.usage
      // 如果运行失败，补上错误提示文字
      if (run.errorMessage) target.error = run.errorMessage
    }

    // 如果右侧面板正好在看这次运行（或还没选中别的），也一并更新右侧轨迹和指标
    if (!activeRunMeta.value.runId || activeRunMeta.value.runId === run.id) {
      // 更新右侧步骤清单
      if (run.stepTraces && run.stepTraces.length > 0) activeTraceSteps.value = run.stepTraces
      // 更新右侧顶部运行指标
      activeRunMeta.value = {
        runId: run.id,
        latencyMs: run.latencyMs,
        totalTokens: run.usage?.totalTokens ?? activeRunMeta.value.totalTokens,
        estimatedCostUsd: run.usage?.estimatedCostUsd ?? activeRunMeta.value.estimatedCostUsd,
        state: run.state
      }
    }
  }

  // 把一次性问答或“断点恢复”接口返回的完整结果应用到气泡与面板上
  function applyChatAskResponse(res: ChatAskResponse, messageId?: string) {
    // 找到对应的 AI 消息气泡
    const target = messageId
      ? messages.value.find((m) => m.id === messageId)
      : messages.value.find((m) => m.agentRunId === res.runId)

    // 如果返回了正式会话编号，更新当前活跃会话
    if (res.conversationId) {
      // 绑定会话编号
      activeConversationId.value = res.conversationId
    }
    // 同步最新运行编号和状态机状态
    activeRunId.value = res.runId
    currentState.value = res.state

    // 把回答正文、引用、轨迹、审批单和费用全部写进气泡
    if (target) {
      // 写入任务编号、状态和证据标记
      target.agentRunId = res.runId
      target.agentState = res.state
      target.grounded = res.grounded
      // 有回答文字就更新正文
      if (res.answer) target.content = res.answer
      // 有引用就更新引用
      if (res.citations) target.citations = res.citations
      // 有步骤轨迹就更新轨迹，并同步生成中文思考步骤
      if (res.stepTraces) {
        target.stepTraces = res.stepTraces
        if (!target.thinkingSteps || target.thinkingSteps.length === 0) {
          target.thinkingSteps = buildStepsFromTraces(res.stepTraces)
        }
      }
      // 有审批单就更新审批单
      if (res.pendingApproval !== undefined) target.pendingApproval = res.pendingApproval
      // 有 Token 统计就更新统计
      if (res.usage) target.usage = res.usage
      // 有耗时就更新耗时
      if (res.latencyMs != null) target.latencyMs = res.latencyMs
      // 标记流式生成结束
      target.streaming = false
    }

    // 同步刷新右侧引用和轨迹面板
    if (res.citations) activeCitations.value = res.citations
    if (res.stepTraces) activeTraceSteps.value = res.stepTraces
    // 刷新右侧顶部运行指标
    activeRunMeta.value = {
      runId: res.runId,
      latencyMs: res.latencyMs,
      totalTokens: res.usage?.totalTokens ?? null,
      estimatedCostUsd: res.usage?.estimatedCostUsd ?? null,
      state: res.state
    }
  }

  // 把气泡里某一条思考步骤按 id 原地更新或追加到末尾
  function upsertThinkingStep(msg: ChatMessage, step: ThinkingStep) {
    // 确保思考步骤数组已初始化
    if (!msg.thinkingSteps) {
      msg.thinkingSteps = []
    }
    // 查找是否已经存在同 id 步骤
    const idx = msg.thinkingSteps.findIndex((s) => s.id === step.id)
    // 已存在就原地合并更新，否则追加一条新步骤
    if (idx >= 0) {
      msg.thinkingSteps[idx] = {
        ...msg.thinkingSteps[idx],
        ...step
      }
    } else {
      msg.thinkingSteps.push(step)
    }
  }

  // 收尾清理：把气泡里还停留在“进行中”转圈的步骤统一改成完成或失败，绝不留下卡死的转圈
  function settleRunningSteps(msg: ChatMessage, finalStatus: 'done' | 'failed') {
    // 没有步骤清单就不用处理
    if (!msg.thinkingSteps || msg.thinkingSteps.length === 0) return
    // 逐条检查还在转圈的步骤并结束它们
    for (const step of msg.thinkingSteps) {
      if (step.status === 'running') {
        step.status = finalStatus
      }
    }
  }

  // 拉下本地“刹车手柄”：立刻切断正在进行的 SSE 流式网络连接
  function abortActiveStream() {
    // 如果当前确实有连接在跑，就发出中断信号
    if (abortController) {
      // 触发浏览器中止 fetch 流
      abortController.abort()
      // 释放手柄引用
      abortController = null
    }
    // 关掉正在流式吐字的标记
    streaming.value = false
  }

  // 发送一条用户提问：立刻展示“连接云端知识引擎”实时步骤，支持冷启动提示与自动重试
  async function sendMessage(rawContent: string) {
    // 去掉问题首尾多余空白
    const content = rawContent.trim()
    // 空内容或者 AI 还在回答上一题时，直接忽略不重复发
    if (!content || streaming.value) return

    // 记录发送时间，并给临时气泡生成前端编号
    const nowIso = new Date().toISOString()
    const tempUserId = `user-${Date.now()}`
    const tempAssistantId = `assistant-${Date.now() + 1}`

    // 先把用户刚问的话马上画进聊天列表，体验零延迟
    messages.value.push({
      id: tempUserId,
      conversationId: activeConversationId.value || undefined,
      role: 'USER',
      content,
      createdAt: nowIso
    })

    // 紧接着放一个 AI 气泡占位，并先推入第 1 条安静的“连接云端知识引擎”实时步骤
    const assistantMsg: ChatMessage = {
      id: tempAssistantId,
      conversationId: activeConversationId.value || undefined,
      role: 'ASSISTANT',
      content: '',
      grounded: null,
      citations: [],
      agentRunId: null,
      agentState: 'PLANNING',
      stepTraces: [],
      thinkingSteps: [
        {
          id: 'connect',
          title: '连接云端知识引擎',
          detail: '正在建立实时流式通道...',
          status: 'running'
        }
      ],
      reasoningText: '',
      pendingApproval: null,
      usage: null,
      createdAt: nowIso,
      streaming: true,
      error: null
    }
    // 把占位气泡推入画布
    messages.value.push(assistantMsg)

    // 进入流式回答状态，并重置本轮的进度与右侧证据栏
    streaming.value = true
    currentState.value = 'PLANNING'
    currentStepMessage.value = '正在建立实时流式通道...'
    activeRunId.value = null
    activeCitations.value = []
    activeTraceSteps.value = []
    selectedCitationIndex.value = null

    // 为这次对话创建新的刹车手柄、防重提交幂等键和冷启动计时器
    abortController = new AbortController()
    const idempotencyKey = generateIdempotencyKey('chat')
    const streamStartedAt = Date.now()
    let receivedAnyEvent = false

    // 启动每秒滴答一次的冷启动观察时钟：超过 3.5 秒还没收到首包就温柔提示正在唤醒 Render
    const connectTicker = setInterval(() => {
      // 一旦后端发来任意一条事件，立刻不再改写连接提示
      if (receivedAnyEvent) return
      const elapsedMs = Date.now() - streamStartedAt
      // 超过 3.5 秒判定云端免费实例可能正在休眠冷启动
      if (elapsedMs >= CHAT_COLD_START_HINT_MS) {
        const msg = messages.value.find((m) => m.id === tempAssistantId)
        if (!msg) return
        const sec = Math.max(4, Math.floor(elapsedMs / 1000))
        // 把第一条步骤原位更新为透明的冷启动倒计时
        upsertThinkingStep(msg, {
          id: 'connect',
          title: '唤醒云端演示服务',
          detail: `Render 免费实例休眠唤醒约需 40–90 秒，已等待 ${sec}s，唤醒后将自动继续...`,
          status: 'running'
        })
      }
    }, 1000)

    // 正式接通后端 SSE 流式问答接口（如果在首包前遇到 502/503/504 断连会自动重试最多 2 次）
    try {
      let retryAttempt = 0
      while (true) {
        try {
          // 发起流式请求，并把每一条实时事件交由 handleStreamEvent 分发处理
          await chatApi.stream(
            {
              conversationId: activeConversationId.value,
              message: content,
              retrievalMode: retrievalMode.value,
              topK: topK.value,
              idempotencyKey,
              ...(selectedWorkspaceId.value ? { workspaceId: selectedWorkspaceId.value } : {})
            },
            {
              // 每收到一个 SSE 事件就找到对应的 AI 气泡更新步骤与正文
              onEvent(eventName, data) {
                // 定位当前正在吐字的那条 AI 消息
                const msg = messages.value.find((m) => m.id === tempAssistantId)
                // 如果用户切换会话把气泡清掉了，直接跳过
                if (!msg) return
                // 收到首个云端事件时立刻把“连接云端知识引擎”标成已完成并记下耗时
                if (!receivedAnyEvent) {
                  receivedAnyEvent = true
                  const connectStep = msg.thinkingSteps?.find((s) => s.id === 'connect')
                  if (connectStep && connectStep.status === 'running') {
                    connectStep.status = 'done'
                    connectStep.durationMs = Math.max(1, Date.now() - streamStartedAt)
                    if (connectStep.title === '连接云端知识引擎') {
                      connectStep.detail = '实时流式通道已就绪'
                    }
                  }
                }
                // 按事件类型更新思考步骤、深度思考、状态、引用、正文或审批卡片
                handleStreamEvent(eventName, data, msg)
              }
            },
            {
              signal: abortController.signal,
              idempotencyKey
            }
          )
          // 顺利流完跳出重试循环
          break
        } catch (err) {
          // 定位当前气泡，检查是否符合冷启动重试条件（未吐字、未手动中断、属于 502/503/504 瞬断）
          const msg = messages.value.find((m) => m.id === tempAssistantId)
          const canRetry =
            !receivedAnyEvent &&
            !msg?.content &&
            !abortController?.signal.aborted &&
            isTransientColdStartError(err) &&
            retryAttempt < COLD_START_MAX_AUTH_RETRIES
          // 不满足重试条件就直接向外抛出给外层 catch 处理
          if (!canRetry) {
            throw err
          }
          // 累计重试次数并把进度透明展示在 connect 步骤上
          retryAttempt += 1
          if (msg) {
            upsertThinkingStep(msg, {
              id: 'connect',
              title: '唤醒云端演示服务',
              detail: `正在重试连接云端服务（第 ${retryAttempt}/${COLD_START_MAX_AUTH_RETRIES} 次）...`,
              status: 'running'
            })
          }
          // 耐心等待 4 秒后再次连接云端
          await waitMs(COLD_START_RETRY_DELAY_MS)
          // 如果等待期间用户点了停止，就不再重发
          if (abortController?.signal.aborted) {
            throw err
          }
        }
      }
    } catch (err) {
      // 出错或被手动中止时，找到那条 AI 气泡更新最终状态
      const msg = messages.value.find((m) => m.id === tempAssistantId)
      // 确保气泡还在画布上
      if (msg) {
        // 如果是用户点“停止”触发的 AbortError，标记为已中断而不是报错
        if (err instanceof DOMException && err.name === 'AbortError') {
          // 还没标成已中断时补上中断标记
          if (msg.agentState !== 'INTERRUPTED') {
            msg.agentState = 'INTERRUPTED'
          }
          // 收尾未完成步骤避免转圈卡死
          settleRunningSteps(msg, 'done')
        } else {
          // 真正的网络或后端异常，标记失败并给一句贴心提示
          msg.agentState = 'FAILED'
          msg.error = isTransientColdStartError(err)
            ? '云端演示后端仍在休眠唤醒中，请稍候片刻再重新发送。'
            : err instanceof Error
              ? err.message
              : '请求流中断'
          // 把仍在运行中的步骤标为失败
          settleRunningSteps(msg, 'failed')
          // 如果一个字都没吐出来就断了，填一句兜底提示
          if (!msg.content) {
            msg.content = '请求处理失败，请检查后端服务状态或重试。'
          }
        }
      }
    } finally {
      // 无论如何一定要清掉冷启动观察定时器
      clearInterval(connectTicker)
      // 无论成功、中断还是报错，最后都要把气泡的“正在打字”光标和残留转圈关掉
      const msg = messages.value.find((m) => m.id === tempAssistantId)
      if (msg) {
        msg.streaming = false
        settleRunningSteps(msg, msg.agentState === 'FAILED' ? 'failed' : 'done')
      }
      // 重置全局流式状态和刹车手柄
      streaming.value = false
      currentStepMessage.value = null
      abortController = null
      // 如果拿到了运行编号，最后拉一次完整轨迹把每一步详情补齐
      if (activeRunId.value) {
        await hydrateRunTrace(activeRunId.value, tempAssistantId)
      }
      // 顺手刷新左侧历史会话列表，把新生成的会话标题显出来
      void fetchConversations()
    }
  }

  // 像铁路扳道工一样，根据后端吐出的不同 SSE 事件名，把数据分别送到对应位置
  function handleStreamEvent(eventName: string, data: unknown, msg: ChatMessage) {
    // 如果收到的是对象就按字典取值，否则给一个空对象兜底
    const obj = (typeof data === 'object' && data !== null ? data : {}) as Record<string, unknown>

    // 只要事件里带了正式的会话编号，立刻记下来绑定到当前对话
    if (typeof obj.conversationId === 'string' && obj.conversationId) {
      activeConversationId.value = obj.conversationId
      msg.conversationId = obj.conversationId
    }
    // 只要事件里带了智能体运行编号，立刻记下来
    if (typeof obj.runId === 'string' && obj.runId) {
      activeRunId.value = obj.runId
      msg.agentRunId = obj.runId
    }

    // 按事件种类分流处理：细粒度步骤、深度思考、进度、引用、打字片段、人工审批、完成或出错
    switch (eventName) {
      // Codex / Antigravity 风格实时细粒度执行步骤广播
      case 'step': {
        // 提取步骤编号（同一编号重复推送时会从 running 原地更新为 done/failed）
        const stepId = String(obj.stepId || obj.id || obj.state || `step-${Date.now()}`)
        const stepState = obj.state as AgentRunState | undefined
        const stepTitle = typeof obj.title === 'string' && obj.title ? obj.title : '执行处理步骤'
        const stepDetail = typeof obj.detail === 'string' ? obj.detail : undefined
        const stepStatus = normalizeStepStatus(obj.status)
        const toolName = typeof obj.toolName === 'string' ? obj.toolName : null
        const durationMs = typeof obj.durationMs === 'number' ? obj.durationMs : null

        // 原地更新或追加到气泡的实时思考步骤时间线
        upsertThinkingStep(msg, {
          id: stepId,
          state: stepState,
          title: stepTitle,
          detail: stepDetail,
          status: stepStatus,
          toolName,
          durationMs
        })

        // 同步更新当前状态站点与简短文案
        if (stepState) {
          currentState.value = stepState
          msg.agentState = stepState
          activeRunMeta.value = {
            ...activeRunMeta.value,
            runId: msg.agentRunId,
            state: stepState
          }
        }
        currentStepMessage.value = stepDetail || stepTitle
        break
      }

      // 大模型实时推送的内部推理过程片段（不混入正式回答正文）
      case 'reasoning': {
        const delta =
          typeof data === 'string'
            ? data
            : typeof obj.delta === 'string'
              ? obj.delta
              : typeof obj.reasoning === 'string'
                ? obj.reasoning
                : ''
        // 追加到深度思考草稿文本中
        if (delta) {
          msg.reasoningText = (msg.reasoningText || '') + delta
        }
        break
      }

      // 状态机走到新站点时的实时进度广播（向下兼容旧事件）
      case 'status': {
        const nextState = obj.state as AgentRunState | undefined
        if (nextState) {
          currentState.value = nextState
          msg.agentState = nextState
          activeRunMeta.value = {
            ...activeRunMeta.value,
            runId: msg.agentRunId,
            state: nextState
          }
        }
        if (typeof obj.message === 'string') {
          currentStepMessage.value = obj.message
        }
        break
      }

      // 知识库检索完毕，送来了原文引用证据列表
      case 'citations': {
        const list = Array.isArray(obj.citations)
          ? (obj.citations as Citation[])
          : Array.isArray(data)
            ? (data as Citation[])
            : []
        msg.citations = list
        activeCitations.value = list
        if (typeof obj.grounded === 'boolean') {
          msg.grounded = obj.grounded
        }
        break
      }

      // AI 正在像打字机一样吐出新的一小段文字
      case 'token': {
        const chunk =
          typeof data === 'string'
            ? data
            : typeof obj.delta === 'string'
              ? obj.delta
              : typeof obj.token === 'string'
                ? obj.token
                : ''
        if (chunk) {
          msg.content += chunk
        }
        break
      }

      // 触发敏感工具操作，AI 按下暂停键等待人类管理员审批
      case 'approval_required': {
        const approval = (obj.approval || obj.pendingApproval || obj) as ApprovalRequest
        msg.agentState = 'AWAITING_APPROVAL'
        currentState.value = 'AWAITING_APPROVAL'
        msg.pendingApproval = approval
        if (!msg.content && approval.actionSummary) {
          msg.content = `该操作属于敏感外部动作，已暂停执行并等待管理员审批：${approval.actionSummary}`
        }
        break
      }

      // 整轮回答全部说完，后端发来最终汇总大礼包
      case 'done': {
        const res = obj as unknown as ChatAskResponse
        const finalState =
          res.state || (msg.pendingApproval ? 'AWAITING_APPROVAL' : 'COMPLETED')
        msg.agentState = finalState
        currentState.value = finalState
        msg.streaming = false
        // 把所有还标着进行中的步骤统一收尾成已完成
        settleRunningSteps(msg, 'done')

        if (typeof res.grounded === 'boolean') {
          msg.grounded = res.grounded
        }
        if (typeof res.answer === 'string' && res.answer && !msg.content) {
          msg.content = res.answer
        }
        if (Array.isArray(res.citations)) {
          msg.citations = res.citations
          activeCitations.value = res.citations
        }
        if (Array.isArray(res.stepTraces)) {
          msg.stepTraces = res.stepTraces
          activeTraceSteps.value = res.stepTraces
        }
        if (res.pendingApproval) {
          msg.pendingApproval = res.pendingApproval
        }
        if (res.usage) {
          msg.usage = res.usage
        }
        if (typeof res.latencyMs === 'number') {
          msg.latencyMs = res.latencyMs
        }

        activeRunMeta.value = {
          runId: msg.agentRunId,
          latencyMs: msg.latencyMs,
          totalTokens: msg.usage?.totalTokens ?? null,
          estimatedCostUsd: msg.usage?.estimatedCostUsd ?? null,
          state: msg.agentState
        }
        break
      }

      // 后端执行中途报错，把失败原因展示在气泡里
      case 'error': {
        msg.agentState = 'FAILED'
        currentState.value = 'FAILED'
        msg.streaming = false
        // 把正在运行的步骤标红成失败
        settleRunningSteps(msg, 'failed')
        msg.error =
          typeof obj.message === 'string'
            ? obj.message
            : typeof data === 'string'
              ? data
              : 'Agent 执行发生错误'
        break
      }
    }
  }

  // 用户点击“停止生成”按钮：先通知后端把任务刹停，再断开本地流连接
  async function interruptActiveRun() {
    const runId = activeRunId.value
    if (runId) {
      try {
        const run = await agentApi.interruptRun(runId)
        applyRunDetailToState(run)
        currentState.value = run.state
      } catch {
        // 哪怕后端刚刚已经跑完报错，下面依然要切断本地流
      }
    }
    abortActiveStream()
  }

  // 从断点继续恢复被中断的智能体任务
  async function resumeRun(runId: string, messageId?: string) {
    const res = await agentApi.resumeRun(runId, generateIdempotencyKey('resume'))
    applyChatAskResponse(res, messageId)
    return res
  }

  // 管理员在聊天卡片上点击“批准”或“拒绝”审批单，并把后续执行结果同步回消息气泡
  async function decideApproval(
    approvalId: string,
    _runId: string,
    approved: boolean,
    comment?: string
  ) {
    const res = await agentApi.decideApproval(
      approvalId,
      { approved, comment },
      generateIdempotencyKey('approval')
    )
    const msg = messages.value.find((m) => m.pendingApproval?.id === approvalId)
    if (msg) {
      msg.pendingApproval = res.approval
      if (res.answer) {
        msg.content = res.answer
      }
    }
    if (res.run) {
      applyRunDetailToState(res.run, msg?.id)
    }
    return res
  }

  // 退出登录或切换账号时把整个聊天仓库彻底倒空，防止不同公司间串数据
  function reset() {
    startNewChat()
    conversations.value = []
    conversationsLoading.value = false
    messagesLoading.value = false
    selectedWorkspaceId.value = ''
  }

  // 把所有聊天状态和交互方法暴露给聊天页、侧边栏和审批卡片使用
  return {
    conversations,
    conversationsLoading,
    activeConversationId,
    messages,
    messagesLoading,
    streaming,
    activeRunId,
    currentState,
    currentStepMessage,
    retrievalMode,
    topK,
    selectedWorkspaceId,
    activeCitations,
    activeTraceSteps,
    activeRunMeta,
    selectedCitationIndex,
    rightPanelOpen,
    rightPanelTab,
    fetchConversations,
    startNewChat,
    reset,
    selectConversation,
    renameConversation,
    deleteConversation,
    inspectMessage,
    focusCitation,
    hydrateRunTrace,
    sendMessage,
    interruptActiveRun,
    resumeRun,
    decideApproval
  }
})
