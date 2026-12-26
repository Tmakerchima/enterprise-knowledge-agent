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
  RetrievalMode
} from '@/types/api'
import { generateIdempotencyKey } from '@/utils/format'

export const useChatStore = defineStore('chat', () => {
  const conversations = ref<Conversation[]>([])
  const conversationsLoading = ref(false)
  const activeConversationId = ref<string | null>(null)
  const messages = ref<ChatMessage[]>([])
  const messagesLoading = ref(false)

  const streaming = ref(false)
  const activeRunId = ref<string | null>(null)
  const currentState = ref<AgentRunState | null>(null)
  const currentStepMessage = ref<string | null>(null)
  const retrievalMode = ref<RetrievalMode>('HYBRID')
  const topK = ref(5)
  const selectedWorkspaceId = ref<string>('')

  const activeCitations = ref<Citation[]>([])
  const activeTraceSteps = ref<AgentStepTrace[]>([])
  const activeRunMeta = ref<{
    runId?: string | null
    latencyMs?: number | null
    totalTokens?: number | null
    estimatedCostUsd?: number | null
    state?: AgentRunState | null
  }>({})
  const selectedCitationIndex = ref<number | null>(null)
  const rightPanelOpen = ref(true)
  const rightPanelTab = ref<'citations' | 'trace'>('citations')

  let abortController: AbortController | null = null

  async function fetchConversations() {
    conversationsLoading.value = true
    try {
      conversations.value = await conversationsApi.list()
      return conversations.value
    } finally {
      conversationsLoading.value = false
    }
  }

  function startNewChat() {
    abortActiveStream()
    activeConversationId.value = null
    messages.value = []
    activeRunId.value = null
    currentState.value = null
    currentStepMessage.value = null
    activeCitations.value = []
    activeTraceSteps.value = []
    activeRunMeta.value = {}
    selectedCitationIndex.value = null
  }

  async function selectConversation(conversationId: string) {
    abortActiveStream()
    activeConversationId.value = conversationId
    messagesLoading.value = true
    selectedCitationIndex.value = null
    try {
      const detail = await conversationsApi.getDetail(conversationId)
      messages.value = detail.messages || []
      const lastAssistant = [...messages.value].reverse().find((m) => m.role === 'ASSISTANT')
      if (lastAssistant) {
        inspectMessage(lastAssistant)
        if (lastAssistant.agentRunId) {
          void hydrateRunTrace(lastAssistant.agentRunId, lastAssistant.id)
        }
      } else {
        activeCitations.value = []
        activeTraceSteps.value = []
        activeRunMeta.value = {}
      }
    } finally {
      messagesLoading.value = false
    }
  }

  async function renameConversation(conversationId: string, title: string) {
    const trimmed = title.trim()
    if (!trimmed) return
    const updated = await conversationsApi.rename(conversationId, trimmed)
    const idx = conversations.value.findIndex((c) => c.id === conversationId)
    if (idx >= 0) {
      conversations.value[idx] = updated
    }
  }

  async function deleteConversation(conversationId: string) {
    await conversationsApi.remove(conversationId)
    conversations.value = conversations.value.filter((c) => c.id !== conversationId)
    if (activeConversationId.value === conversationId) {
      startNewChat()
    }
  }

  function inspectMessage(message: ChatMessage) {
    activeCitations.value = message.citations || []
    activeTraceSteps.value = message.stepTraces || []
    activeRunMeta.value = {
      runId: message.agentRunId,
      latencyMs: message.latencyMs,
      totalTokens: message.usage?.totalTokens ?? null,
      estimatedCostUsd: message.usage?.estimatedCostUsd ?? null,
      state: message.agentState
    }
    if (message.agentRunId && (!message.stepTraces || message.stepTraces.length === 0)) {
      void hydrateRunTrace(message.agentRunId, message.id)
    }
  }

  function focusCitation(index: number, message?: ChatMessage) {
    if (message) {
      inspectMessage(message)
    }
    selectedCitationIndex.value = index
    rightPanelOpen.value = true
    rightPanelTab.value = 'citations'
  }

  async function hydrateRunTrace(runId: string, messageId?: string) {
    try {
      const run = await agentApi.getRun(runId)
      applyRunDetailToState(run, messageId)
    } catch {
      // non-fatal if trace fetch fails
    }
  }

  function applyRunDetailToState(run: AgentRunDetail, messageId?: string) {
    const target = messageId
      ? messages.value.find((m) => m.id === messageId)
      : messages.value.find((m) => m.agentRunId === run.id)

    if (target) {
      target.agentState = run.state
      if (run.stepTraces && run.stepTraces.length > 0) target.stepTraces = run.stepTraces
      if (run.pendingApproval !== undefined) target.pendingApproval = run.pendingApproval
      if (run.grounded !== undefined && run.grounded !== null) target.grounded = run.grounded
      if (run.finalAnswer && (!target.content || run.state === 'COMPLETED')) {
        target.content = run.finalAnswer
      }
      if (run.latencyMs != null) target.latencyMs = run.latencyMs
      if (run.usage) target.usage = run.usage
      if (run.errorMessage) target.error = run.errorMessage
    }

    if (!activeRunMeta.value.runId || activeRunMeta.value.runId === run.id) {
      if (run.stepTraces && run.stepTraces.length > 0) activeTraceSteps.value = run.stepTraces
      activeRunMeta.value = {
        runId: run.id,
        latencyMs: run.latencyMs,
        totalTokens: run.usage?.totalTokens ?? activeRunMeta.value.totalTokens,
        estimatedCostUsd: run.usage?.estimatedCostUsd ?? activeRunMeta.value.estimatedCostUsd,
        state: run.state
      }
    }
  }

  function applyChatAskResponse(res: ChatAskResponse, messageId?: string) {
    const target = messageId
      ? messages.value.find((m) => m.id === messageId)
      : messages.value.find((m) => m.agentRunId === res.runId)

    if (res.conversationId) {
      activeConversationId.value = res.conversationId
    }
    activeRunId.value = res.runId
    currentState.value = res.state

    if (target) {
      target.agentRunId = res.runId
      target.agentState = res.state
      target.grounded = res.grounded
      if (res.answer) target.content = res.answer
      if (res.citations) target.citations = res.citations
      if (res.stepTraces) target.stepTraces = res.stepTraces
      if (res.pendingApproval !== undefined) target.pendingApproval = res.pendingApproval
      if (res.usage) target.usage = res.usage
      if (res.latencyMs != null) target.latencyMs = res.latencyMs
      target.streaming = false
    }

    if (res.citations) activeCitations.value = res.citations
    if (res.stepTraces) activeTraceSteps.value = res.stepTraces
    activeRunMeta.value = {
      runId: res.runId,
      latencyMs: res.latencyMs,
      totalTokens: res.usage?.totalTokens ?? null,
      estimatedCostUsd: res.usage?.estimatedCostUsd ?? null,
      state: res.state
    }
  }

  function abortActiveStream() {
    if (abortController) {
      abortController.abort()
      abortController = null
    }
    streaming.value = false
  }

  async function sendMessage(rawContent: string) {
    const content = rawContent.trim()
    if (!content || streaming.value) return

    const nowIso = new Date().toISOString()
    const tempUserId = `user-${Date.now()}`
    const tempAssistantId = `assistant-${Date.now() + 1}`

    messages.value.push({
      id: tempUserId,
      conversationId: activeConversationId.value || undefined,
      role: 'USER',
      content,
      createdAt: nowIso
    })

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
      pendingApproval: null,
      usage: null,
      createdAt: nowIso,
      streaming: true,
      error: null
    }
    messages.value.push(assistantMsg)

    streaming.value = true
    currentState.value = 'PLANNING'
    currentStepMessage.value = '正在规划执行步骤...'
    activeRunId.value = null
    activeCitations.value = []
    activeTraceSteps.value = []
    selectedCitationIndex.value = null

    abortController = new AbortController()
    const idempotencyKey = generateIdempotencyKey('chat')

    try {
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
          onEvent(eventName, data) {
            const msg = messages.value.find((m) => m.id === tempAssistantId)
            if (!msg) return
            handleStreamEvent(eventName, data, msg)
          }
        },
        {
          signal: abortController.signal,
          idempotencyKey
        }
      )
    } catch (err) {
      const msg = messages.value.find((m) => m.id === tempAssistantId)
      if (msg) {
        if (err instanceof DOMException && err.name === 'AbortError') {
          if (msg.agentState !== 'INTERRUPTED') {
            msg.agentState = 'INTERRUPTED'
          }
        } else {
          msg.agentState = 'FAILED'
          msg.error = err instanceof Error ? err.message : '请求流中断'
          if (!msg.content) {
            msg.content = '请求处理失败，请检查后端服务状态或重试。'
          }
        }
      }
    } finally {
      const msg = messages.value.find((m) => m.id === tempAssistantId)
      if (msg) {
        msg.streaming = false
      }
      streaming.value = false
      currentStepMessage.value = null
      abortController = null
      if (activeRunId.value) {
        await hydrateRunTrace(activeRunId.value, tempAssistantId)
      }
      void fetchConversations()
    }
  }

  function handleStreamEvent(eventName: string, data: unknown, msg: ChatMessage) {
    const obj = (typeof data === 'object' && data !== null ? data : {}) as Record<string, unknown>

    if (typeof obj.conversationId === 'string' && obj.conversationId) {
      activeConversationId.value = obj.conversationId
      msg.conversationId = obj.conversationId
    }
    if (typeof obj.runId === 'string' && obj.runId) {
      activeRunId.value = obj.runId
      msg.agentRunId = obj.runId
    }

    switch (eventName) {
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

      case 'done': {
        const res = obj as unknown as ChatAskResponse
        const finalState =
          res.state || (msg.pendingApproval ? 'AWAITING_APPROVAL' : 'COMPLETED')
        msg.agentState = finalState
        currentState.value = finalState
        msg.streaming = false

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

      case 'error': {
        msg.agentState = 'FAILED'
        currentState.value = 'FAILED'
        msg.streaming = false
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

  async function interruptActiveRun() {
    const runId = activeRunId.value
    if (runId) {
      try {
        const run = await agentApi.interruptRun(runId)
        applyRunDetailToState(run)
        currentState.value = run.state
      } catch {
        // still abort local stream even if run already finished
      }
    }
    abortActiveStream()
  }

  async function resumeRun(runId: string, messageId?: string) {
    const res = await agentApi.resumeRun(runId, generateIdempotencyKey('resume'))
    applyChatAskResponse(res, messageId)
    return res
  }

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

  function reset() {
    startNewChat()
    conversations.value = []
    conversationsLoading.value = false
    messagesLoading.value = false
    selectedWorkspaceId.value = ''
  }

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
