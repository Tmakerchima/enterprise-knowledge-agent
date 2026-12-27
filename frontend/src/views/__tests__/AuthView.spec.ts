import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import AuthView from '@/views/AuthView.vue'
import { authApi, healthApi } from '@/api/endpoints'
import { ApiError } from '@/api/client'
import { isTransientColdStartError } from '@/utils/coldStart'
import type { AuthResponse, DemoStatusResponse, HealthResponse } from '@/types/api'

const okHealth: HealthResponse = {
  status: 'UP',
  database: 'UP',
  vectorStoreMode: 'pgvector',
  aiProvider: 'local-test',
  aiConfigured: false
}

const okDemoStatus: DemoStatusResponse = {
  enabled: true,
  workspaceName: '星辰智联科技有限公司（演示空间）',
  accounts: [
    {
      email: 'global-admin@knowledge.demo',
      displayName: '全球管理员（全平台 12 家企业 · 全部文档）',
      role: 'GLOBAL_ADMIN',
      department: 'GENERAL',
      demoPassword: 'DemoGlobalPassword!2026'
    },
    {
      email: 'admin@starlinktech.demo',
      displayName: '演示管理员',
      role: 'ADMIN',
      department: 'GENERAL',
      demoPassword: 'DemoAdminPassword!2026'
    },
    {
      email: 'finance@starlinktech.demo',
      displayName: '演示财务',
      role: 'MEMBER',
      department: 'FINANCE',
      demoPassword: 'DemoFinancePassword!2026'
    },
    {
      email: 'member@starlinktech.demo',
      displayName: '演示员工',
      role: 'MEMBER',
      department: 'ENGINEERING',
      demoPassword: 'DemoMemberPassword!2026'
    }
  ]
}

const okAuthResponse: AuthResponse = {
  accessToken: 'jwt-live',
  tokenType: 'Bearer',
  expiresIn: 86400,
  user: {
    id: 'u-1',
    workspaceId: 'ws-1',
    email: 'admin@starlinktech.demo',
    fullName: '演示管理员',
    role: 'ADMIN',
    department: 'GENERAL',
    active: true,
    createdAt: '2026-01-01T00:00:00Z'
  },
  workspace: {
    id: 'ws-1',
    name: '星辰智联科技有限公司（演示空间）'
  }
}

async function mountAuthView() {
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div>Home</div>' } },
      { path: '/auth', component: AuthView },
      { path: '/dashboard', component: { template: '<div>Dashboard</div>' } }
    ]
  })
  await router.push('/auth')
  await router.isReady()

  const wrapper = mount(AuthView, {
    global: {
      plugins: [pinia, router]
    }
  })
  return { wrapper, router }
}

describe('AuthView Render cold-start resilience', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    localStorage.clear()
    vi.restoreAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('classifies transient cold-start errors vs real auth/config errors accurately', () => {
    expect(isTransientColdStartError(new ApiError({ status: 502, message: 'Bad Gateway' }))).toBe(true)
    expect(isTransientColdStartError(new ApiError({ status: 503, message: 'Service Unavailable' }))).toBe(true)
    expect(isTransientColdStartError(new ApiError({ status: 504, message: 'Gateway Timeout' }))).toBe(true)
    expect(isTransientColdStartError(new TypeError('Failed to fetch'))).toBe(true)
    expect(isTransientColdStartError(new ApiError({ status: 401, message: 'Invalid credentials' }))).toBe(false)
    expect(
      isTransientColdStartError(
        new ApiError({ status: 503, code: 'AI_NOT_CONFIGURED', message: 'Missing API key' })
      )
    ).toBe(false)
  })

  it('shows wake-up banner with ticking seconds when initial /api/health hangs > 2.5s and clears on 200 UP', async () => {
    let resolveHealth!: (v: HealthResponse) => void
    const pendingHealth = new Promise<HealthResponse>((resolve) => {
      resolveHealth = resolve
    })
    vi.spyOn(healthApi, 'getHealth').mockReturnValueOnce(pendingHealth)
    vi.spyOn(authApi, 'demoStatus')
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(okDemoStatus)

    const { wrapper } = await mountAuthView()
    await flushPromises()

    // Before 2.5s threshold, banner stays hidden for fast warm boots
    expect(wrapper.find('[data-testid="cold-start-banner"]').exists()).toBe(false)

    // After 2.6s hang, calm indigo banner appears with elapsed seconds
    await vi.advanceTimersByTimeAsync(2600)
    await flushPromises()
    expect(wrapper.find('[data-testid="cold-start-banner"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="cold-start-banner"]').text()).toContain('已等待 2s')

    // Tick 2 more seconds
    await vi.advanceTimersByTimeAsync(2000)
    expect(wrapper.find('[data-testid="cold-start-banner"]').text()).toContain('已等待 4s')

    // Backend finishes cold start -> banner dismisses and demo cards reload
    resolveHealth(okHealth)
    await flushPromises()
    expect(wrapper.find('[data-testid="cold-start-banner"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="demo-status-panel"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('shows calm indigo wake-up banner when cold-booting, polls /api/health every 4s, then dismisses and loads demo cards', async () => {
    const healthSpy = vi
      .spyOn(healthApi, 'getHealth')
      .mockRejectedValueOnce(new ApiError({ status: 503, message: 'Starting up' }))
      .mockResolvedValueOnce(okHealth)

    const demoSpy = vi
      .spyOn(authApi, 'demoStatus')
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(okDemoStatus)

    const { wrapper } = await mountAuthView()
    await flushPromises()

    // Immediate 503 enters waking state and renders banner with elapsed seconds
    const banner = wrapper.find('[data-testid="cold-start-banner"]')
    expect(banner.exists()).toBe(true)
    expect(banner.text()).toContain('正在唤醒云端演示后端（Render 免费实例休眠唤醒约需 40–90 秒）')
    expect(wrapper.find('[data-testid="demo-status-panel"]').exists()).toBe(false)

    // Advance 4 seconds -> automatic health poll succeeds -> banner disappears & demo cards load!
    await vi.advanceTimersByTimeAsync(4100)
    await flushPromises()

    expect(healthSpy).toHaveBeenCalledTimes(2)
    expect(demoSpy).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="cold-start-banner"]').exists()).toBe(false)
    const demoPanel = wrapper.find('[data-testid="demo-status-panel"]')
    expect(demoPanel.exists()).toBe(true)
    expect(demoPanel.text()).toContain('admin@starlinktech.demo')
    expect(demoPanel.text()).toContain('finance@starlinktech.demo')
    expect(demoPanel.text()).toContain('member@starlinktech.demo')

    wrapper.unmount()
  })

  it('automatically retries Login on transient 503 / network error and succeeds once backend wakes', async () => {
    vi.spyOn(healthApi, 'getHealth').mockResolvedValue(okHealth)
    vi.spyOn(authApi, 'demoStatus').mockResolvedValue(okDemoStatus)

    const loginSpy = vi
      .spyOn(authApi, 'login')
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(okAuthResponse)

    const { wrapper, router } = await mountAuthView()
    await flushPromises()

    await wrapper.find('input[type="email"]').setValue('admin@starlinktech.demo')
    await wrapper.find('input[type="password"]').setValue('DemoAdmin!2026')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    // First attempt failed with transient network error -> retry message visible
    expect(loginSpy).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[data-testid="retry-status-text"]').text()).toContain(
      '正在等待云端后端唤醒并自动重试登录'
    )

    // Advance past 4s retry backoff -> 2nd attempt succeeds and navigates to /dashboard!
    await vi.advanceTimersByTimeAsync(4100)
    await flushPromises()

    expect(loginSpy).toHaveBeenCalledTimes(2)
    expect(router.currentRoute.value.path).toBe('/dashboard')

    wrapper.unmount()
  })

  it('does NOT retry on 401 invalid credentials and shows error immediately', async () => {
    vi.spyOn(healthApi, 'getHealth').mockResolvedValue(okHealth)
    vi.spyOn(authApi, 'demoStatus').mockResolvedValue(okDemoStatus)

    const loginSpy = vi
      .spyOn(authApi, 'login')
      .mockRejectedValueOnce(new ApiError({ status: 401, code: 'INVALID_CREDENTIALS', message: '邮箱或密码错误' }))

    const { wrapper } = await mountAuthView()
    await flushPromises()

    await wrapper.find('input[type="email"]').setValue('admin@starlinktech.demo')
    await wrapper.find('input[type="password"]').setValue('wrong-pass')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(loginSpy).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[role="alert"]').text()).toContain('邮箱或密码错误')
    expect(wrapper.find('[data-testid="retry-status-text"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('auto-fills BOTH email and demoPassword and clears errorMessage when clicking a demo account card', async () => {
    vi.spyOn(healthApi, 'getHealth').mockResolvedValue(okHealth)
    vi.spyOn(authApi, 'demoStatus').mockResolvedValue(okDemoStatus)
    vi.spyOn(authApi, 'login').mockRejectedValueOnce(
      new ApiError({ status: 401, code: 'INVALID_CREDENTIALS', message: '旧密码错误' })
    )

    const { wrapper } = await mountAuthView()
    await flushPromises()

    // Simulate wrong Chrome autofill password triggering a 401 error
    const emailInput = wrapper.find('input[type="email"]')
    const passwordInput = wrapper.find('[data-testid="login-password-input"]')
    await emailInput.setValue('stale@wrong.com')
    await passwordInput.setValue('WrongBrowserAutofill')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[role="alert"]').text()).toContain('旧密码错误')

    // Click GLOBAL_ADMIN demo card -> overwrites both email & password and clears error alert
    const globalCard = wrapper.find('[data-testid="demo-account-global_admin"]')
    expect(globalCard.exists()).toBe(true)
    expect(globalCard.html()).toContain('bg-violet-600')
    await globalCard.trigger('click')
    await flushPromises()

    expect((emailInput.element as HTMLInputElement).value).toBe('global-admin@knowledge.demo')
    expect((passwordInput.element as HTMLInputElement).value).toBe('DemoGlobalPassword!2026')
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('toggles password visibility between password and text on both Login and Register tabs', async () => {
    vi.spyOn(healthApi, 'getHealth').mockResolvedValue(okHealth)
    vi.spyOn(authApi, 'demoStatus').mockResolvedValue(okDemoStatus)

    const { wrapper } = await mountAuthView()
    await flushPromises()

    // Login tab password eye toggle
    const loginInput = wrapper.find('[data-testid="login-password-input"]')
    const loginToggle = wrapper.find('[data-testid="toggle-login-password"]')
    expect(loginInput.attributes('type')).toBe('password')
    expect(loginToggle.attributes('aria-label')).toBe('显示密码')

    await loginToggle.trigger('click')
    expect(loginInput.attributes('type')).toBe('text')
    expect(loginToggle.attributes('aria-label')).toBe('隐藏密码')

    await loginToggle.trigger('click')
    expect(loginInput.attributes('type')).toBe('password')

    // Switch to Register tab and test register password eye toggle
    const registerTabBtn = wrapper.findAll('button').find((b) => b.text().includes('创建企业工作区'))
    expect(registerTabBtn).toBeDefined()
    await registerTabBtn!.trigger('click')

    const regInput = wrapper.find('[data-testid="register-password-input"]')
    const regToggle = wrapper.find('[data-testid="toggle-register-password"]')
    expect(regInput.attributes('type')).toBe('password')
    expect(regToggle.attributes('aria-label')).toBe('显示密码')

    await regToggle.trigger('click')
    expect(regInput.attributes('type')).toBe('text')
    expect(regToggle.attributes('aria-label')).toBe('隐藏密码')

    wrapper.unmount()
  })
})
