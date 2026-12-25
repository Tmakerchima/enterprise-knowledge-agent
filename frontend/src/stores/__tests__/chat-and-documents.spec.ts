import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'
import { agentApi, chatApi, conversationsApi, documentsApi } from '@/api/endpoints'
import type { DocumentItem } from '@/types/api'

describe('useChatStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('handles SSE stream events (status -> citations -> token -> done) and updates right panel', async () => {
    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(agentApi, 'getRun').mockResolvedValueOnce({
      id: 'run-1',
      conversationId: 'conv-1',
      userMessage: '差旅住宿标准？',
      state: 'COMPLETED',
      grounded: true,
      finalAnswer: '一线城市 650元/晚 [1]',
      latencyMs: 145,
      createdAt: '2026-01-01T00:00:00Z',
      stepTraces: [
        {
          id: 'st-1',
          stepOrder: 1,
          fromState: 'PLANNING',
          toState: 'RETRIEVING',
          stepName: 'rag_search',
          toolName: 'rag_search',
          latencyMs: 32
        }
      ],
      usage: { promptTokens: 200, completionTokens: 60, totalTokens: 260, estimatedCostUsd: 0.0001 }
    })

    vi.spyOn(chatApi, 'stream').mockImplementationOnce(async (_body, handlers) => {
      handlers.onEvent(
        'status',
        { runId: 'run-1', conversationId: 'conv-1', state: 'RETRIEVING', message: '检索中...' },
        ''
      )
      handlers.onEvent(
        'citations',
        {
          runId: 'run-1',
          grounded: true,
          citations: [
            {
              index: 1,
              documentTitle: '差旅报销制度',
              fileName: '02-travel-reimbursement-policy.md',
              snippet: '一线城市 650元/晚',
              score: 0.92
            }
          ]
        },
        ''
      )
      handlers.onEvent('token', { runId: 'run-1', delta: '一线城市 650元/晚 [1]' }, '')
      handlers.onEvent(
        'done',
        {
          conversationId: 'conv-1',
          runId: 'run-1',
          state: 'COMPLETED',
          grounded: true,
          answer: '一线城市 650元/晚 [1]',
          latencyMs: 145
        },
        ''
      )
    })

    const store = useChatStore()
    await store.sendMessage('差旅住宿标准？')

    expect(store.activeConversationId).toBe('conv-1')
    expect(store.messages).toHaveLength(2)
    expect(store.messages[1].content).toBe('一线城市 650元/晚 [1]')
    expect(store.messages[1].grounded).toBe(true)
    expect(store.activeCitations).toHaveLength(1)
    expect(store.activeTraceSteps).toHaveLength(1)
    expect(store.streaming).toBe(false)
  })

  it('handles AWAITING_APPROVAL SSE event and ADMIN approval decision flow', async () => {
    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(agentApi, 'getRun').mockResolvedValueOnce({
      id: 'run-approval',
      userMessage: '发布全员公告',
      state: 'AWAITING_APPROVAL',
      createdAt: '2026-01-01T00:00:00Z'
    })

    vi.spyOn(chatApi, 'stream').mockImplementationOnce(async (_body, handlers) => {
      handlers.onEvent(
        'approval_required',
        {
          runId: 'run-approval',
          approval: {
            id: 'apr-1',
            runId: 'run-approval',
            toolName: 'publish_policy_notice',
            actionSummary: '发布差旅报销新规通知',
            argumentsJson: '{"title":"差旅通知"}',
            status: 'PENDING',
            createdAt: '2026-01-01T00:00:00Z'
          }
        },
        ''
      )
      handlers.onEvent(
        'done',
        {
          conversationId: 'conv-2',
          runId: 'run-approval',
          state: 'AWAITING_APPROVAL',
          grounded: true
        },
        ''
      )
    })

    const decideSpy = vi.spyOn(agentApi, 'decideApproval').mockResolvedValueOnce({
      approval: {
        id: 'apr-1',
        runId: 'run-approval',
        toolName: 'publish_policy_notice',
        status: 'APPROVED',
        reviewComment: '核对无误',
        createdAt: '2026-01-01T00:00:00Z',
        reviewedAt: '2026-01-01T00:05:00Z'
      },
      run: {
        id: 'run-approval',
        userMessage: '发布全员公告',
        state: 'COMPLETED',
        finalAnswer: '公告已成功发布。',
        createdAt: '2026-01-01T00:00:00Z'
      },
      answer: '公告已成功发布。'
    })

    const store = useChatStore()
    await store.sendMessage('发布全员公告')
    expect(store.messages[1].agentState).toBe('AWAITING_APPROVAL')
    expect(store.messages[1].pendingApproval?.status).toBe('PENDING')

    await store.decideApproval('apr-1', 'run-approval', true, '核对无误')
    expect(decideSpy).toHaveBeenCalledTimes(1)
    expect(store.messages[1].agentState).toBe('COMPLETED')
    expect(store.messages[1].pendingApproval?.status).toBe('APPROVED')
    expect(store.messages[1].content).toBe('公告已成功发布。')
  })
})

describe('useDocumentsStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    vi.useFakeTimers()
  })

  afterEach(() => {
    useDocumentsStore().stopPolling()
    vi.useRealTimers()
  })

  it('uploads document with Idempotency-Key and polls until READY', async () => {
    const pendingDoc: DocumentItem = {
      id: 'doc-1',
      title: '差旅制度',
      fileName: 'travel.md',
      fileSizeBytes: 2048,
      accessLevel: 'ALL_EMPLOYEES',
      status: 'PENDING',
      chunkCount: 0,
      createdAt: '2026-01-01T00:00:00Z'
    }
    const readyDoc: DocumentItem = { ...pendingDoc, status: 'READY', chunkCount: 8 }

    const uploadSpy = vi.spyOn(documentsApi, 'upload').mockResolvedValueOnce(pendingDoc)
    const listSpy = vi.spyOn(documentsApi, 'list').mockResolvedValueOnce([readyDoc])

    const store = useDocumentsStore()
    const fakeFile = new File(['# 差旅'], 'travel.md', { type: 'text/markdown' })
    await store.uploadDocument({ file: fakeFile, accessLevel: 'ALL_EMPLOYEES' })

    expect(uploadSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        accessLevel: 'ALL_EMPLOYEES',
        idempotencyKey: expect.stringMatching(/^doc-upload-/)
      })
    )
    expect(store.hasProcessingDocuments).toBe(true)

    await vi.advanceTimersByTimeAsync(2600)
    expect(listSpy).toHaveBeenCalledTimes(1)
    expect(store.documents[0].status).toBe('READY')
    expect(store.hasProcessingDocuments).toBe(false)
  })
})
