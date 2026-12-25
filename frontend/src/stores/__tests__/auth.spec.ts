import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'
import { authApi, healthApi } from '@/api/endpoints'
import type { AuthResponse } from '@/types/api'

const mockAuthResponse: AuthResponse = {
  accessToken: 'jwt-abc-123',
  tokenType: 'Bearer',
  expiresIn: 86400,
  user: {
    id: 'u-1',
    workspaceId: 'ws-1',
    email: 'admin@starlinktech.demo',
    fullName: '张明',
    role: 'ADMIN',
    department: 'GENERAL',
    active: true,
    createdAt: '2026-01-01T00:00:00Z'
  },
  workspace: {
    id: 'ws-1',
    name: '星辰智联科技有限公司',
    slug: 'starlink-tech',
    plan: 'ENTERPRISE'
  }
}

describe('useAuthStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('persists session on login and computes RBAC role flags', async () => {
    vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockAuthResponse)
    const store = useAuthStore()

    await store.login({ email: 'admin@starlinktech.demo', password: 'password123' })

    expect(store.isAuthenticated).toBe(true)
    expect(store.isAdmin).toBe(true)
    expect(store.isFinanceOrAdmin).toBe(true)
    expect(localStorage.getItem('eka_access_token')).toBe('jwt-abc-123')
  })

  it('hydrates from localStorage and refreshes /auth/me on init', async () => {
    localStorage.setItem('eka_access_token', 'saved-jwt')
    vi.spyOn(authApi, 'me').mockResolvedValueOnce({
      user: {
        ...mockAuthResponse.user,
        role: 'MEMBER',
        department: 'FINANCE'
      },
      workspace: mockAuthResponse.workspace
    })

    const store = useAuthStore()
    await store.init()

    expect(store.initialized).toBe(true)
    expect(store.isAuthenticated).toBe(true)
    expect(store.isAdmin).toBe(false)
    expect(store.isFinanceOrAdmin).toBe(true)
  })

  it('clears persisted session on logout', async () => {
    vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockAuthResponse)
    const store = useAuthStore()
    await store.login({ email: 'admin@starlinktech.demo', password: 'password123' })

    store.logout()
    expect(store.isAuthenticated).toBe(false)
    expect(localStorage.getItem('eka_access_token')).toBeNull()
  })

  it('fetches demo status and health status gracefully', async () => {
    vi.spyOn(authApi, 'demoStatus').mockResolvedValueOnce({
      enabled: true,
      workspaceName: '星辰智联（演示）',
      accounts: [{ email: 'admin@starlinktech.demo', role: 'ADMIN', department: 'GENERAL' }]
    })
    vi.spyOn(healthApi, 'getHealth').mockResolvedValueOnce({
      status: 'UP',
      database: 'UP',
      vectorStoreMode: 'jdbc',
      aiProvider: 'local-test',
      aiConfigured: false
    })

    const store = useAuthStore()
    await store.fetchDemoStatus()
    await store.fetchHealth()

    expect(store.demoStatus?.enabled).toBe(true)
    expect(store.health?.status).toBe('UP')
    expect(store.health?.vectorStoreMode).toBe('jdbc')
  })

  it('clears in-memory chat and document stores on logout and account switch (zero cross-tenant/RBAC leakage)', async () => {
    const authStore = useAuthStore()
    const chatStore = useChatStore()
    const docsStore = useDocumentsStore()

    vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockAuthResponse)
    await authStore.login({ email: 'admin@starlinktech.demo', password: 'password123' })

    // Simulate ADMIN viewing ADMIN_ONLY contract data in chat & documents stores
    chatStore.activeConversationId = 'conv-admin-secret'
    chatStore.conversations = [
      {
        id: 'conv-admin-secret',
        title: '合同违约金条款',
        messageCount: 2,
        createdAt: '2026-01-01T00:00:00Z',
        updatedAt: '2026-01-01T00:00:00Z'
      }
    ]
    chatStore.messages = [
      {
        id: 'm-1',
        role: 'ASSISTANT',
        content: '合同总额20%或最低50万元 [1]',
        grounded: true,
        citations: [
          {
            index: 1,
            documentTitle: '合同管理规范',
            fileName: '05-contract-management-policy.md',
            snippet: '保密违约金为合同总额20%或最低50万元',
            accessLevel: 'ADMIN_ONLY'
          }
        ],
        createdAt: '2026-01-01T00:00:00Z'
      }
    ]
    chatStore.activeCitations = chatStore.messages[0].citations || []
    chatStore.activeTraceSteps = [{ id: 'st-1', stepName: 'rag_search' }]

    docsStore.documents = [
      {
        id: 'doc-admin-only',
        title: '合同管理规范',
        fileName: '05-contract-management-policy.md',
        fileSizeBytes: 1024,
        accessLevel: 'ADMIN_ONLY',
        status: 'READY',
        chunkCount: 5,
        createdAt: '2026-01-01T00:00:00Z'
      }
    ]
    docsStore.selectedDocument = docsStore.documents[0]
    docsStore.chunks = [
      {
        id: 'chunk-secret',
        documentId: 'doc-admin-only',
        chunkIndex: 0,
        content: '仅管理员可见的违约金条款',
        accessLevel: 'ADMIN_ONLY'
      }
    ]

    // Logout must wipe all tenant/RBAC in-memory caches immediately
    authStore.logout()

    expect(authStore.isAuthenticated).toBe(false)
    expect(chatStore.activeConversationId).toBeNull()
    expect(chatStore.conversations).toEqual([])
    expect(chatStore.messages).toEqual([])
    expect(chatStore.activeCitations).toEqual([])
    expect(chatStore.activeTraceSteps).toEqual([])
    expect(docsStore.documents).toEqual([])
    expect(docsStore.selectedDocument).toBeNull()
    expect(docsStore.chunks).toEqual([])

    // Also verify direct login switch without explicit logout clears stale state
    chatStore.messages = [
      { id: 'm-stale', role: 'USER', content: 'stale', createdAt: '2026-01-01T00:00:00Z' }
    ]
    vi.spyOn(authApi, 'login').mockResolvedValueOnce({
      ...mockAuthResponse,
      accessToken: 'jwt-member-b',
      user: {
        ...mockAuthResponse.user,
        id: 'u-2',
        workspaceId: 'ws-2',
        email: 'member@tenant-b.com',
        role: 'MEMBER',
        department: 'ENGINEERING'
      },
      workspace: { id: 'ws-2', name: 'Tenant B' }
    })

    await authStore.login({ email: 'member@tenant-b.com', password: 'password123' })
    expect(chatStore.messages).toEqual([])
    expect(authStore.isAdmin).toBe(false)
  })
})
