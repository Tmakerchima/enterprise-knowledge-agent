import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import ChatView from '@/views/ChatView.vue'
import DashboardView from '@/views/DashboardView.vue'
import DocumentsView from '@/views/DocumentsView.vue'
import SettingsView from '@/views/SettingsView.vue'
import AuthView from '@/views/AuthView.vue'
import {
  adminApi,
  agentApi,
  authApi,
  conversationsApi,
  documentsApi,
  healthApi,
  workspaceApi
} from '@/api/endpoints'
import type { UserProfile, WorkspaceSummary } from '@/types/api'

const sampleWorkspaces: WorkspaceSummary[] = [
  {
    id: 'ws-global',
    name: '全球管理平台 (Global Admin)',
    slug: 'global-platform-admin',
    plan: 'PLATFORM',
    documentCount: 0,
    chunkCount: 0,
    userCount: 1
  },
  {
    id: 'ws-starlink',
    name: '星辰智联科技有限公司',
    slug: 'starlink-tech-demo',
    plan: 'ENTERPRISE',
    documentCount: 5,
    chunkCount: 48,
    userCount: 3
  },
  {
    id: 'ws-gitlab',
    name: 'GitLab Inc.',
    slug: 'gitlab-inc',
    plan: 'ENTERPRISE',
    documentCount: 16,
    chunkCount: 840,
    userCount: 0
  }
]

const globalAdminUser: UserProfile = {
  id: 'u-global',
  workspaceId: 'ws-global',
  workspaceName: '全球管理平台 (Global Admin)',
  email: 'global-admin@knowledge.demo',
  fullName: '全球管理员',
  role: 'GLOBAL_ADMIN',
  department: 'GENERAL',
  active: true,
  createdAt: '2026-01-01T00:00:00Z'
}

const tenantAdminUser: UserProfile = {
  id: 'u-admin',
  workspaceId: 'ws-starlink',
  workspaceName: '星辰智联科技有限公司',
  email: 'admin@starlinktech.demo',
  fullName: '星辰智联管理员',
  role: 'ADMIN',
  department: 'GENERAL',
  active: true,
  createdAt: '2026-01-01T00:00:00Z'
}

const tenantMemberUser: UserProfile = {
  id: 'u-member',
  workspaceId: 'ws-starlink',
  workspaceName: '星辰智联科技有限公司',
  email: 'member@starlinktech.demo',
  fullName: '普通员工',
  role: 'MEMBER',
  department: 'ENGINEERING',
  active: true,
  createdAt: '2026-01-01T00:00:00Z'
}

async function makeRouter(initialPath: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div />' } },
      { path: '/auth', component: AuthView },
      { path: '/dashboard', component: DashboardView },
      { path: '/chat/:conversationId?', component: ChatView },
      { path: '/documents', component: DocumentsView },
      { path: '/knowledge', component: { template: '<div />' } },
      { path: '/history', component: { template: '<div />' } },
      { path: '/settings', component: SettingsView }
    ]
  })
  await router.push(initialPath)
  await router.isReady()
  return router
}

describe('GLOBAL_ADMIN & strict multi-tenant UI isolation', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('computes isGlobalAdmin / isAdmin / isFinanceOrAdmin and clears workspaces + scope on logout', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    const chat = useChatStore()

    vi.spyOn(workspaceApi, 'listWorkspaces').mockResolvedValueOnce(sampleWorkspaces)

    auth.persistSession('jwt-global', globalAdminUser, sampleWorkspaces[0])
    expect(auth.isGlobalAdmin).toBe(true)
    expect(auth.isAdmin).toBe(true)
    expect(auth.isFinanceOrAdmin).toBe(true)

    await auth.fetchWorkspaces()
    chat.selectedWorkspaceId = 'ws-gitlab'
    expect(auth.workspaces).toHaveLength(3)

    auth.logout()
    expect(auth.isGlobalAdmin).toBe(false)
    expect(auth.workspaces).toEqual([])
    expect(chat.selectedWorkspaceId).toBe('')

    auth.persistSession('jwt-admin', tenantAdminUser, sampleWorkspaces[1])
    expect(auth.isGlobalAdmin).toBe(false)
    expect(auth.isAdmin).toBe(true)
  })

  it('ChatView shows ONLY StarLink Tech prompts and hides scope selector for single-tenant users', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.persistSession('jwt-admin', tenantAdminUser, sampleWorkspaces[1])

    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    const router = await makeRouter('/chat')

    const wrapper = mount(ChatView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="chat-workspace-scope"]').exists()).toBe(false)
    const chipsText = wrapper.find('[data-testid="sample-prompt-chips"]').text()
    expect(chipsText).toContain('公司的差旅住宿报销标准是多少？')
    expect(chipsText).toContain('员工年假、病假和考勤制度是怎样的？')
    expect(chipsText).not.toContain('GitLab')
    expect(chipsText).not.toContain('Google')
    expect(chipsText).not.toContain('Netflix')
    expect(chipsText).not.toContain('Basecamp')

    wrapper.unmount()
  })

  it('ChatView shows workspace scope dropdown and multi-company prompts for GLOBAL_ADMIN', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.persistSession('jwt-global', globalAdminUser, sampleWorkspaces[0])

    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(workspaceApi, 'listWorkspaces').mockResolvedValue(sampleWorkspaces)
    const router = await makeRouter('/chat')

    const wrapper = mount(ChatView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    const scopeSelect = wrapper.find('[data-testid="chat-workspace-scope"]')
    expect(scopeSelect.exists()).toBe(true)
    expect(scopeSelect.text()).toContain('全部企业租户')
    expect(scopeSelect.text()).toContain('GitLab Inc.')

    const chipsText = wrapper.find('[data-testid="sample-prompt-chips"]').text()
    expect(chipsText).toContain('GitLab')
    expect(chipsText).toContain('Google')
    expect(chipsText).toContain('Netflix')
    expect(chipsText).toContain('Basecamp')

    wrapper.unmount()
  })

  it('DashboardView renders Global Multi-Tenant Distribution for GLOBAL_ADMIN and Single-Tenant Banner for Tenant ADMIN', async () => {
    vi.spyOn(documentsApi, 'list').mockResolvedValue([
      {
        id: 'd-1',
        workspaceId: 'ws-starlink',
        workspaceName: '星辰智联科技有限公司',
        title: '差旅管理与报销制度',
        fileName: '02-travel-reimbursement-policy.md',
        fileSizeBytes: 4096,
        category: 'TRAVEL',
        accessLevel: 'ALL_EMPLOYEES',
        status: 'READY',
        chunkCount: 12,
        createdAt: '2026-01-01T00:00:00Z'
      }
    ])
    vi.spyOn(adminApi, 'overview').mockResolvedValue({
      totalDocuments: 53,
      readyDocuments: 53,
      processingDocuments: 0,
      failedDocuments: 0,
      totalChunks: 2551,
      totalUsers: 4,
      totalConversations: 2,
      totalQueries: 10,
      pendingApprovals: 0,
      avgRetrievalLatencyMs: 25,
      totalTokens: 1000,
      estimatedCostUsd: 0.001,
      workspaceCount: 12,
      globalScope: true
    })
    vi.spyOn(agentApi, 'listApprovals').mockResolvedValue([])
    vi.spyOn(workspaceApi, 'listWorkspaces').mockResolvedValue(sampleWorkspaces)

    // 1. GLOBAL_ADMIN view
    const piniaGlobal = createPinia()
    setActivePinia(piniaGlobal)
    useAuthStore().persistSession('jwt-global', globalAdminUser, sampleWorkspaces[0])
    const router1 = await makeRouter('/dashboard')
    const globalWrapper = mount(DashboardView, { global: { plugins: [piniaGlobal, router1] } })
    await flushPromises()

    expect(globalWrapper.find('[data-testid="dashboard-global-banner"]').exists()).toBe(true)
    expect(globalWrapper.find('[data-testid="global-tenant-distribution-card"]').text()).toContain(
      'GitLab Inc.'
    )
    globalWrapper.unmount()

    // 2. Single-tenant ADMIN view
    const piniaTenant = createPinia()
    setActivePinia(piniaTenant)
    useAuthStore().persistSession('jwt-admin', tenantAdminUser, sampleWorkspaces[1])
    const router2 = await makeRouter('/dashboard')
    const tenantWrapper = mount(DashboardView, { global: { plugins: [piniaTenant, router2] } })
    await flushPromises()

    expect(tenantWrapper.find('[data-testid="dashboard-tenant-banner"]').text()).toContain(
      '星辰智联科技有限公司 · 单租户数据隔离空间'
    )
    expect(tenantWrapper.find('[data-testid="global-tenant-distribution-card"]').exists()).toBe(false)
    expect(tenantWrapper.text()).not.toContain('GitLab Inc.')
    tenantWrapper.unmount()
  })

  it('SettingsView hides GLOBAL_ADMIN role option from Tenant ADMIN to enforce RBAC guardrails', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().persistSession('jwt-admin', tenantAdminUser, sampleWorkspaces[1])

    vi.spyOn(healthApi, 'getHealth').mockResolvedValue({
      status: 'UP',
      database: 'UP',
      vectorStoreMode: 'pgvector',
      aiProvider: 'local-test',
      aiConfigured: false
    })
    vi.spyOn(workspaceApi, 'getWorkspace').mockResolvedValue(sampleWorkspaces[1])
    vi.spyOn(workspaceApi, 'listUsers').mockResolvedValue([tenantAdminUser, tenantMemberUser])
    vi.spyOn(adminApi, 'usage').mockResolvedValue({
      totalPromptTokens: 100,
      totalCompletionTokens: 50,
      totalTokens: 150,
      estimatedCostUsd: 0.0001,
      requestCount: 1
    })

    const router = await makeRouter('/settings')
    const wrapper = mount(SettingsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    const roleSelect = wrapper.find('[data-testid="user-role-select"]')
    expect(roleSelect.exists()).toBe(true)
    expect(roleSelect.text()).toContain('ADMIN')
    expect(roleSelect.text()).toContain('MEMBER')
    expect(roleSelect.text()).not.toContain('GLOBAL_ADMIN')
    expect(wrapper.text()).not.toContain('所属工作区')

    wrapper.unmount()
  })

  it('AuthView highlights GLOBAL_ADMIN demo account distinctly among 4 dynamic demo accounts', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(healthApi, 'getHealth').mockResolvedValue({
      status: 'UP',
      database: 'UP',
      vectorStoreMode: 'pgvector',
      aiProvider: 'local-test',
      aiConfigured: false
    })
    vi.spyOn(authApi, 'demoStatus').mockResolvedValue({
      enabled: true,
      workspaceName: '星辰智联科技有限公司（演示空间）',
      accounts: [
        {
          email: 'global-admin@knowledge.demo',
          displayName: '全球管理员（全平台 12 家企业 · 全部文档）',
          role: 'GLOBAL_ADMIN',
          department: 'GENERAL'
        },
        {
          email: 'admin@starlinktech.demo',
          displayName: '星辰智联管理员（仅本公司 5 份文档）',
          role: 'ADMIN',
          department: 'GENERAL'
        },
        {
          email: 'finance@starlinktech.demo',
          displayName: '星辰智联财务专员',
          role: 'MEMBER',
          department: 'FINANCE'
        },
        {
          email: 'member@starlinktech.demo',
          displayName: '星辰智联普通员工',
          role: 'MEMBER',
          department: 'ENGINEERING'
        }
      ]
    })

    const router = await makeRouter('/auth')
    const wrapper = mount(AuthView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    const globalBtn = wrapper.find('[data-testid="demo-account-global_admin"]')
    expect(globalBtn.exists()).toBe(true)
    expect(globalBtn.text()).toContain('GLOBAL_ADMIN · 全平台 12 家企业')
    expect(wrapper.find('[data-testid="demo-account-admin"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('ADHD calm progressive disclosure: ChatView collapses right drawer & options by default; DocumentsView collapses upload zone behind modal button', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.persistSession('jwt-global', globalAdminUser, sampleWorkspaces[0])

    vi.spyOn(conversationsApi, 'list').mockResolvedValue([])
    vi.spyOn(workspaceApi, 'listWorkspaces').mockResolvedValue(sampleWorkspaces)
    vi.spyOn(documentsApi, 'list').mockResolvedValue([])

    // 1. ChatView defaults right drawer & retrieval options bar to collapsed
    const chatRouter = await makeRouter('/chat')
    const chatWrapper = mount(ChatView, { global: { plugins: [pinia, chatRouter] } })
    await flushPromises()
    const chatStore = useChatStore()

    expect(chatStore.rightPanelOpen).toBe(false)
    const optionsBar = chatWrapper.find('[data-testid="retrieval-options-bar"]')
    expect((optionsBar.element as HTMLElement).style.display).toBe('none')

    await chatWrapper.find('[data-testid="toggle-retrieval-options"]').trigger('click')
    expect((optionsBar.element as HTMLElement).style.display).toBe('')

    await chatWrapper.find('[data-testid="toggle-citation-panel"]').trigger('click')
    expect(chatStore.rightPanelOpen).toBe(true)
    chatWrapper.unmount()

    // 2. DocumentsView keeps upload zone tucked behind "+ 上传文档" modal button
    const docsRouter = await makeRouter('/documents')
    const docsWrapper = mount(DocumentsView, { global: { plugins: [pinia, docsRouter] } })
    await flushPromises()

    expect(docsWrapper.find('[data-testid="upload-modal"]').exists()).toBe(false)
    await docsWrapper.find('[data-testid="open-upload-modal"]').trigger('click')
    expect(docsWrapper.find('[data-testid="upload-modal"]').exists()).toBe(true)
    expect(docsWrapper.find('[data-testid="upload-target-workspace"]').exists()).toBe(true)
    docsWrapper.unmount()
  })
})
