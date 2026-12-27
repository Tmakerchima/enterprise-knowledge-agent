import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ThinkingStepsCard from '@/components/ThinkingStepsCard.vue'
import { buildStepsFromTraces, useChatStore } from '@/stores/chat'
import { agentApi, chatApi, conversationsApi } from '@/api/endpoints'
import { ApiError } from '@/api/client'
import type { ThinkingStep } from '@/types/api'

describe('ThinkingStepsCard component & live SSE thinking steps', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('expands while streaming, auto-collapses once finished, and toggles open on click', async () => {
    const steps: ThinkingStep[] = [
      { id: 'plan', title: '完成意图规划', detail: '选定工具 rag_search', status: 'done', toolName: 'rag_search', durationMs: 12 },
      { id: 'rag', title: '知识库检索完成', detail: '命中 5 条切片（最高分 0.88）', status: 'done', toolName: 'rag_search', durationMs: 42 },
      { id: 'synth', title: '大模型思考并生成回答', detail: '调用 deepseek-flash...', status: 'running' }
    ]

    const wrapper = mount(ThinkingStepsCard, {
      props: {
        steps,
        reasoningText: '先核对一线城市标准为650元/晚',
        streaming: true,
        totalLatencyMs: null
      }
    })

    // Expanded while streaming
    expect(wrapper.find('[data-testid="thinking-steps-body"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-testid="thinking-step-item"]')).toHaveLength(3)
    expect(wrapper.find('[data-testid="reasoning-box"]').text()).toContain('650元/晚')

    // Transitions to done -> auto-collapses to calm 1-line summary bar
    await wrapper.setProps({
      steps: steps.map((s) => ({ ...s, status: 'done', durationMs: s.durationMs ?? 2346 })),
      streaming: false,
      totalLatencyMs: 2400
    })
    expect(wrapper.find('[data-testid="thinking-steps-body"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="thinking-steps-toggle"]').text()).toContain('已完成 3 步')
    expect(wrapper.find('[data-testid="thinking-steps-toggle"]').text()).toContain('2.40 s')

    // User clicks toggle to inspect details anytime
    await wrapper.find('[data-testid="thinking-steps-toggle"]').trigger('click')
    expect(wrapper.find('[data-testid="thinking-steps-body"]').exists()).toBe(true)
  })

  it('upserts SSE event:step running->done and accumulates event:reasoning without polluting answer content', async () => {
    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(agentApi, 'getRun').mockResolvedValueOnce({
      id: 'run-step-1',
      conversationId: 'conv-step-1',
      userMessage: '差旅住宿标准？',
      state: 'COMPLETED',
      grounded: true,
      finalAnswer: '一线城市 650元/晚 [1]',
      latencyMs: 620,
      createdAt: '2026-01-01T00:00:00Z'
    })

    vi.spyOn(chatApi, 'stream').mockImplementationOnce(async (_body, handlers) => {
      handlers.onEvent(
        'step',
        {
          runId: 'run-step-1',
          conversationId: 'conv-step-1',
          stepId: 'execute_rag_search',
          state: 'RETRIEVING',
          title: '混合检索企业知识库',
          detail: '正在融合向量与关键词...',
          status: 'running',
          toolName: 'rag_search'
        },
        ''
      )
      handlers.onEvent(
        'step',
        {
          runId: 'run-step-1',
          conversationId: 'conv-step-1',
          stepId: 'execute_rag_search',
          state: 'RETRIEVING',
          title: '知识库检索完成',
          detail: '命中 5 条切片（最高分 0.89）',
          status: 'done',
          toolName: 'rag_search',
          durationMs: 38
        },
        ''
      )
      handlers.onEvent('reasoning', { runId: 'run-step-1', delta: '查到一线城市650元/晚，' }, '')
      handlers.onEvent('reasoning', { runId: 'run-step-1', delta: '组织带引用回答。' }, '')
      handlers.onEvent('token', { runId: 'run-step-1', delta: '一线城市 650元/晚 [1]' }, '')
      handlers.onEvent(
        'done',
        {
          conversationId: 'conv-step-1',
          runId: 'run-step-1',
          state: 'COMPLETED',
          grounded: true,
          latencyMs: 620
        },
        ''
      )
    })

    const store = useChatStore()
    await store.sendMessage('差旅住宿标准？')

    const assistant = store.messages[1]
    expect(assistant.content).toBe('一线城市 650元/晚 [1]')
    expect(assistant.reasoningText).toBe('查到一线城市650元/晚，组织带引用回答。')
    expect(assistant.thinkingSteps).toHaveLength(2)
    expect(assistant.thinkingSteps?.[0]).toMatchObject({ id: 'connect', status: 'done' })
    expect(assistant.thinkingSteps?.[1]).toMatchObject({
      id: 'execute_rag_search',
      title: '知识库检索完成',
      detail: '命中 5 条切片（最高分 0.89）',
      status: 'done',
      durationMs: 38
    })
  })

  it('updates connect step to cold-start wake-up hint after 3.5s and auto-retries transient 503', async () => {
    vi.useFakeTimers()
    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(agentApi, 'getRun').mockResolvedValueOnce({
      id: 'run-cold',
      conversationId: 'conv-cold',
      userMessage: '年假几天？',
      state: 'COMPLETED',
      grounded: true,
      finalAnswer: '司龄满 1 年享 8 天年假 [1]',
      latencyMs: 310,
      createdAt: '2026-01-01T00:00:00Z'
    })

    let releaseFirstAttempt!: () => void
    const streamSpy = vi
      .spyOn(chatApi, 'stream')
      .mockImplementationOnce(
        () =>
          new Promise<void>((_resolve, reject) => {
            releaseFirstAttempt = () => reject(new ApiError({ status: 503, message: 'Waking up' }))
          })
      )
      .mockImplementationOnce(async (_body, handlers) => {
        handlers.onEvent('token', { runId: 'run-cold', delta: '司龄满 1 年享 8 天年假 [1]' }, '')
        handlers.onEvent(
          'done',
          { conversationId: 'conv-cold', runId: 'run-cold', state: 'COMPLETED', grounded: true },
          ''
        )
      })

    const store = useChatStore()
    const sendPromise = store.sendMessage('年假几天？')

    // Initially shows calm connecting step
    expect(store.messages[1].thinkingSteps?.[0].title).toBe('连接云端知识引擎')

    // After 4s with no bytes yet -> switches to Render cold-start wake-up hint!
    await vi.advanceTimersByTimeAsync(4100)
    expect(store.messages[1].thinkingSteps?.[0].title).toBe('唤醒云端演示服务')
    expect(store.messages[1].thinkingSteps?.[0].detail).toContain('Render 免费实例休眠唤醒')

    // First attempt returns 503 -> triggers retry message -> 4s later succeeds cleanly
    releaseFirstAttempt()
    await vi.advanceTimersByTimeAsync(4100)
    await sendPromise

    expect(streamSpy).toHaveBeenCalledTimes(2)
    expect(store.messages[1].content).toContain('8 天年假')
    expect(store.messages[1].thinkingSteps?.every((s) => s.status === 'done')).toBe(true)
  })

  it('converts historical DB AgentStepTrace records (including rewrite_query) into readable Chinese ThinkingSteps', () => {
    const steps = buildStepsFromTraces([
      {
        id: 't0',
        stepOrder: 1,
        fromState: 'CREATED',
        toState: 'PLANNING',
        stepName: 'rewrite_query',
        outputJson: JSON.stringify({ effectiveQuery: '去西藏出差算几线城市，公司的差旅住宿报销标准是多少？' }),
        latencyMs: 18
      },
      { id: 't1', stepOrder: 2, fromState: 'CREATED', toState: 'PLANNING', stepName: 'plan_execution', latencyMs: 5 },
      { id: 't2', stepOrder: 3, fromState: 'PLANNING', toState: 'RETRIEVING', stepName: 'execute_rag_search', toolName: 'rag_search', latencyMs: 41 },
      { id: 't3', stepOrder: 4, fromState: 'RETRIEVING', toState: 'COMPLETED', stepName: 'synthesize_answer', latencyMs: 1200 }
    ])

    expect(steps).toHaveLength(4)
    expect(steps[0]).toMatchObject({
      title: '结合上文补全追问',
      detail: '改写为独立检索句：「去西藏出差算几线城市，公司的差旅住宿报销标准是多少？」',
      durationMs: 18,
      status: 'done'
    })
    expect(steps[1].title).toBe('完成意图规划')
    expect(steps[2]).toMatchObject({ title: '知识库检索完成', toolName: 'rag_search', durationMs: 41, status: 'done' })
    expect(steps[3].title).toBe('回答生成完成')
  })
})
