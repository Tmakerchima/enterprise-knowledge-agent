import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import CitationTracePanel from '@/components/CitationTracePanel.vue'
import ApprovalCard from '@/components/ApprovalCard.vue'
import ChatView from '@/views/ChatView.vue'
import { agentApi, chatApi, conversationsApi } from '@/api/endpoints'
import { useChatStore } from '@/stores/chat'
import type { ApprovalRequest, Conversation } from '@/types/api'

describe('UI Components', () => {
  it('MarkdownRenderer emits citation-click when inline chip is clicked', async () => {
    const wrapper = mount(MarkdownRenderer, {
      props: {
        content: '根据差旅政策 [1]，一线城市报销上限为 650 元 [2]。'
      }
    })

    const chips = wrapper.findAll('[data-citation-index]')
    expect(chips).toHaveLength(2)
    await chips[1].trigger('click')

    expect(wrapper.emitted('citation-click')).toEqual([[2]])
  })

  it('CitationTracePanel displays citations and switches to Agent Trace tab', async () => {
    const wrapper = mount(CitationTracePanel, {
      props: {
        tab: 'citations',
        citations: [
          {
            index: 1,
            documentTitle: '差旅管理与报销制度',
            fileName: '02-travel-reimbursement-policy.md',
            pageNumber: 1,
            sectionTitle: '2.2 酒店住宿费上限',
            snippet: '一线城市（北上广深）650元/晚',
            score: 0.91,
            accessLevel: 'ALL_EMPLOYEES'
          }
        ],
        steps: [
          {
            id: 's1',
            stepOrder: 1,
            fromState: 'CREATED',
            toState: 'PLANNING',
            stepName: 'plan_execution',
            latencyMs: 12
          }
        ],
        selectedCitationIndex: 1,
        runMeta: {
          runId: 'run-abcdef12',
          latencyMs: 180,
          totalTokens: 420,
          estimatedCostUsd: 0.0002,
          state: 'COMPLETED'
        }
      }
    })

    expect(wrapper.findAll('[data-testid="citation-item"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('差旅管理与报销制度')
    expect(wrapper.text()).toContain('0.910')

    await wrapper.setProps({ tab: 'trace' })
    expect(wrapper.text()).toContain('CREATED → PLANNING')
    expect(wrapper.text()).toContain('420')
  })

  it('ApprovalCard enforces ADMIN-only approval controls and emits decision', async () => {
    const approval: ApprovalRequest = {
      id: 'apr-99',
      runId: 'run-99',
      toolName: 'publish_policy_notice',
      actionSummary: '向全员发布新差旅标准',
      argumentsJson: '{"title":"差旅标准更新","audience":"ALL_EMPLOYEES"}',
      status: 'PENDING',
      createdAt: '2026-01-01T00:00:00Z'
    }

    // MEMBER cannot approve
    const memberView = mount(ApprovalCard, {
      props: { approval, canApprove: false }
    })
    expect(memberView.find('[data-testid="approve-btn"]').exists()).toBe(false)
    expect(memberView.text()).toContain('ADMIN')

    // ADMIN can approve with comment
    const adminView = mount(ApprovalCard, {
      props: { approval, canApprove: true }
    })
    await adminView.find('input').setValue('合规，批准发布')
    await adminView.find('[data-testid="approve-btn"]').trigger('click')

    expect(adminView.emitted('decide')).toEqual([
      [
        {
          approvalId: 'apr-99',
          runId: 'run-99',
          approved: true,
          comment: '合规，批准发布'
        }
      ]
    ])
  })

  it('ChatView does NOT abort an in-flight prompt when slow fetchConversations resolves over WAN', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)

    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/chat/:conversationId?', component: ChatView }]
    })
    await router.push('/chat')
    await router.isReady()

    let resolveConvs!: (value: Conversation[]) => void
    const pendingConvs = new Promise<Conversation[]>((resolve) => {
      resolveConvs = resolve
    })
    vi.spyOn(conversationsApi, 'list').mockReturnValueOnce(pendingConvs).mockResolvedValue([])
    vi.spyOn(agentApi, 'getRun').mockResolvedValue({
      id: 'run-wan',
      conversationId: 'conv-wan',
      userMessage: '公司的差旅住宿报销标准是多少？',
      state: 'COMPLETED',
      grounded: true,
      finalAnswer: '一线城市 650 元/晚 [1]',
      createdAt: '2026-01-01T00:00:00Z'
    })

    let emitStreamDone!: () => void
    vi.spyOn(chatApi, 'stream').mockImplementationOnce(async (_body, handlers, options) => {
      handlers.onEvent('status', { runId: 'run-wan', conversationId: 'conv-wan', state: 'RETRIEVING' }, '')
      await new Promise<void>((resolve) => {
        emitStreamDone = () => {
          expect(options?.signal?.aborted).toBe(false)
          handlers.onEvent('token', { runId: 'run-wan', delta: '一线城市 650 元/晚 [1]' }, '')
          handlers.onEvent(
            'done',
            { conversationId: 'conv-wan', runId: 'run-wan', state: 'COMPLETED', grounded: true },
            ''
          )
          resolve()
        }
      })
    })

    mount(ChatView, {
      global: {
        plugins: [pinia, router]
      }
    })

    const chatStore = useChatStore()
    // User immediately sends a message before slow GET /conversations finishes
    const sendPromise = chatStore.sendMessage('公司的差旅住宿报销标准是多少？')
    expect(chatStore.streaming).toBe(true)
    expect(chatStore.messages).toHaveLength(2)

    // Now the slow initial fetchConversations() resolves over WAN
    resolveConvs([])
    await flushPromises()

    // Active stream & messages MUST remain intact (not aborted/cleared!)
    expect(chatStore.streaming).toBe(true)
    expect(chatStore.messages).toHaveLength(2)

    emitStreamDone()
    await sendPromise
    expect(chatStore.messages[1].content).toContain('650')
    vi.restoreAllMocks()
  })
})
