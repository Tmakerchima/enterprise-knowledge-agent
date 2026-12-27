<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Sparkles,
  LogIn,
  Building2,
  AlertCircle,
  Loader2,
  ArrowLeft,
  Users,
  Info,
  Sun,
  Moon,
  CloudCog,
  Globe,
  Eye,
  EyeOff
} from 'lucide-vue-next'
import { healthApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { useToastStore } from '@/stores/toast'
import { ApiError } from '@/api/client'
import type { DemoAccountInfo } from '@/types/api'
import { departmentLabel } from '@/utils/format'
import {
  COLD_START_MAX_AUTH_RETRIES,
  COLD_START_POLL_INTERVAL_MS,
  COLD_START_RETRY_DELAY_MS,
  COLD_START_SLOW_THRESHOLD_MS,
  isTransientColdStartError,
  withColdStartRetry
} from '@/utils/coldStart'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const theme = useThemeStore()
const toast = useToastStore()

const activeTab = ref<'login' | 'register'>(
  route.query.tab === 'register' ? 'register' : 'login'
)

const loginForm = reactive({
  email: '',
  password: ''
})

const registerForm = reactive({
  workspaceName: '',
  fullName: '',
  email: '',
  password: ''
})

const errorMessage = ref<string | null>(null)
const fieldErrors = ref<Record<string, string>>({})
const showLoginPassword = ref(false)
const showRegisterPassword = ref(false)

// Cold-start warm-up & retry state (handles Render Free Tier idle spin-down gracefully)
const backendWaking = ref(false)
const backendReady = ref(false)
const wakingElapsedSec = ref(0)
const submitting = ref(false)
const retryStatusText = ref<string | null>(null)

let unmounted = false
let warmupStartedAt = 0
let slowThresholdTimer: ReturnType<typeof setTimeout> | null = null
let elapsedTicker: ReturnType<typeof setInterval> | null = null
let healthPollTimer: ReturnType<typeof setTimeout> | null = null
let probingHealth = false

const isBusy = computed(() => auth.loading || submitting.value)

const redirectTarget = computed(() => {
  const r = route.query.redirect
  return typeof r === 'string' && r.startsWith('/') ? r : '/dashboard'
})

function clearWarmupTimers() {
  if (slowThresholdTimer) {
    clearTimeout(slowThresholdTimer)
    slowThresholdTimer = null
  }
  if (elapsedTicker) {
    clearInterval(elapsedTicker)
    elapsedTicker = null
  }
  if (healthPollTimer) {
    clearTimeout(healthPollTimer)
    healthPollTimer = null
  }
}

function enterWakingState(force = false) {
  if (unmounted) return
  if (force) {
    backendReady.value = false
    if (!backendWaking.value) {
      warmupStartedAt = Date.now()
    }
  } else if (backendReady.value) {
    return
  }
  if (!warmupStartedAt) {
    warmupStartedAt = Date.now()
  }
  backendWaking.value = true
  wakingElapsedSec.value = Math.max(1, Math.floor((Date.now() - warmupStartedAt) / 1000))
  if (!elapsedTicker) {
    elapsedTicker = setInterval(() => {
      if (unmounted) return
      wakingElapsedSec.value = Math.max(1, Math.floor((Date.now() - warmupStartedAt) / 1000))
    }, 1000)
  }
}

function scheduleNextHealthPoll() {
  if (unmounted || backendReady.value || healthPollTimer) return
  healthPollTimer = setTimeout(() => {
    healthPollTimer = null
    void probeBackendHealth()
  }, COLD_START_POLL_INTERVAL_MS)
}

async function probeBackendHealth() {
  if (unmounted || backendReady.value || probingHealth) return
  probingHealth = true
  try {
    const res = await healthApi.getHealth()
    if (unmounted) return
    if (res && res.status === 'UP') {
      auth.health = res
      backendReady.value = true
      backendWaking.value = false
      clearWarmupTimers()
      if (!auth.demoStatus?.enabled) {
        void auth.fetchDemoStatus()
      }
      return
    }
    enterWakingState()
    scheduleNextHealthPoll()
  } catch {
    if (unmounted) return
    enterWakingState()
    scheduleNextHealthPoll()
  } finally {
    probingHealth = false
  }
}

function startBackendWarmup() {
  if (unmounted || backendReady.value) return
  warmupStartedAt = Date.now()
  if (!slowThresholdTimer) {
    slowThresholdTimer = setTimeout(() => {
      slowThresholdTimer = null
      if (!backendReady.value && !unmounted) {
        enterWakingState()
      }
    }, COLD_START_SLOW_THRESHOLD_MS)
  }
  void probeBackendHealth()
  void auth.fetchDemoStatus()
}

function switchTab(tab: 'login' | 'register') {
  activeTab.value = tab
  errorMessage.value = null
  fieldErrors.value = {}
  showLoginPassword.value = false
  showRegisterPassword.value = false
}

function selectDemoAccount(acc: DemoAccountInfo) {
  switchTab('login')
  loginForm.email = acc.email
  loginForm.password = acc.demoPassword || ''
  if (acc.demoPassword) {
    toast.info('已自动填入账号与密码，可直接点击登录', acc.email)
  } else {
    toast.info('已填入演示账号邮箱，请输入密码后登录', acc.email)
  }
}

async function handleLogin() {
  errorMessage.value = null
  fieldErrors.value = {}
  retryStatusText.value = null
  if (!loginForm.email.trim() || !loginForm.password) {
    errorMessage.value = '请输入邮箱和密码'
    return
  }

  submitting.value = true
  const slowSubmitTimer = setTimeout(() => {
    if (submitting.value && !backendReady.value) {
      enterWakingState()
    }
  }, COLD_START_SLOW_THRESHOLD_MS)

  try {
    await withColdStartRetry(
      () =>
        auth.login({
          email: loginForm.email.trim(),
          password: loginForm.password
        }),
      {
        maxRetries: COLD_START_MAX_AUTH_RETRIES,
        retryDelayMs: COLD_START_RETRY_DELAY_MS,
        shouldAbort: () => unmounted,
        onRetry(attempt, maxRetries) {
          enterWakingState(true)
          scheduleNextHealthPoll()
          retryStatusText.value = `正在等待云端后端唤醒并自动重试登录...（第 ${attempt}/${maxRetries} 次重试）`
        }
      }
    )
    backendReady.value = true
    backendWaking.value = false
    retryStatusText.value = null
    clearWarmupTimers()
    toast.success('登录成功', `欢迎回来，${auth.user?.fullName || ''}`)
    await router.push(redirectTarget.value)
  } catch (err) {
    if (isTransientColdStartError(err)) {
      enterWakingState(true)
      scheduleNextHealthPoll()
      errorMessage.value =
        '云端演示后端仍在冷启动唤醒中（Render 免费实例休眠唤醒约需 40–90 秒），请等待上方状态就绪后再点击登录。'
    } else if (err instanceof ApiError) {
      errorMessage.value = err.message
      fieldErrors.value = err.validationErrors || {}
    } else {
      errorMessage.value = err instanceof Error ? err.message : '登录失败，请检查网络或服务状态'
    }
  } finally {
    clearTimeout(slowSubmitTimer)
    submitting.value = false
    retryStatusText.value = null
  }
}

async function handleRegister() {
  errorMessage.value = null
  fieldErrors.value = {}
  retryStatusText.value = null
  if (
    !registerForm.workspaceName.trim() ||
    !registerForm.fullName.trim() ||
    !registerForm.email.trim() ||
    registerForm.password.length < 8
  ) {
    errorMessage.value = '请填写完整信息，密码至少 8 位字符'
    return
  }

  submitting.value = true
  const slowSubmitTimer = setTimeout(() => {
    if (submitting.value && !backendReady.value) {
      enterWakingState()
    }
  }, COLD_START_SLOW_THRESHOLD_MS)

  try {
    await withColdStartRetry(
      () =>
        auth.register({
          workspaceName: registerForm.workspaceName.trim(),
          fullName: registerForm.fullName.trim(),
          email: registerForm.email.trim(),
          password: registerForm.password
        }),
      {
        maxRetries: COLD_START_MAX_AUTH_RETRIES,
        retryDelayMs: COLD_START_RETRY_DELAY_MS,
        shouldAbort: () => unmounted,
        onRetry(attempt, maxRetries) {
          enterWakingState(true)
          scheduleNextHealthPoll()
          retryStatusText.value = `正在等待云端后端唤醒并自动重试注册...（第 ${attempt}/${maxRetries} 次重试）`
        }
      }
    )
    backendReady.value = true
    backendWaking.value = false
    retryStatusText.value = null
    clearWarmupTimers()
    toast.success('工作区创建成功', `已初始化企业工作区 ${registerForm.workspaceName}`)
    await router.push('/dashboard')
  } catch (err) {
    if (isTransientColdStartError(err)) {
      enterWakingState(true)
      scheduleNextHealthPoll()
      errorMessage.value =
        '云端演示后端仍在冷启动唤醒中（Render 免费实例休眠唤醒约需 40–90 秒），请等待上方状态就绪后再点击注册。'
    } else if (err instanceof ApiError) {
      errorMessage.value = err.message
      fieldErrors.value = err.validationErrors || {}
    } else {
      errorMessage.value = err instanceof Error ? err.message : '注册失败，请重试'
    }
  } finally {
    clearTimeout(slowSubmitTimer)
    submitting.value = false
    retryStatusText.value = null
  }
}

onMounted(() => {
  startBackendWarmup()
})

onUnmounted(() => {
  unmounted = true
  clearWarmupTimers()
})
</script>

<template>
  <div class="flex min-h-screen flex-col bg-slate-50 dark:bg-[#0b0d12]">
    <!-- Top bar -->
    <div class="flex items-center justify-between px-4 py-4 sm:px-8">
      <RouterLink to="/" class="btn-ghost text-xs">
        <ArrowLeft class="h-3.5 w-3.5" />
        返回首页
      </RouterLink>
      <button type="button" class="btn-ghost !p-2" @click="theme.toggle()">
        <Sun v-if="theme.mode === 'dark'" class="h-4 w-4 text-amber-400" />
        <Moon v-else class="h-4 w-4" />
      </button>
    </div>

    <div class="mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-4 pb-12">
      <!-- Brand header -->
      <div class="mb-6 text-center">
        <div
          class="mx-auto flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-600 to-violet-600 text-white shadow-card"
        >
          <Sparkles class="h-5 w-5" />
        </div>
        <h1 class="mt-4 text-xl font-bold tracking-tight text-slate-900 dark:text-white">
          Enterprise Knowledge Agent
        </h1>
        <p class="mt-1 text-xs text-slate-500 dark:text-slate-400">
          登录企业工作区，或创建专属多租户知识库空间
        </p>
      </div>

      <!-- Auth Card -->
      <div class="card p-6">
        <!-- Tabs -->
        <div class="grid grid-cols-2 rounded-lg bg-slate-100 p-1 dark:bg-slate-800/80">
          <button
            type="button"
            class="flex items-center justify-center gap-1.5 rounded-md py-1.5 text-xs font-medium transition-all"
            :class="
              activeTab === 'login'
                ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
                : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
            "
            @click="switchTab('login')"
          >
            <LogIn class="h-3.5 w-3.5" />
            账号登录
          </button>
          <button
            type="button"
            class="flex items-center justify-center gap-1.5 rounded-md py-1.5 text-xs font-medium transition-all"
            :class="
              activeTab === 'register'
                ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
                : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
            "
            @click="switchTab('register')"
          >
            <Building2 class="h-3.5 w-3.5" />
            创建企业工作区
          </button>
        </div>

        <!-- Error banner -->
        <div
          v-if="errorMessage"
          class="mt-4 flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700 dark:border-rose-900/60 dark:bg-rose-950/40 dark:text-rose-300"
          role="alert"
        >
          <AlertCircle class="mt-0.5 h-4 w-4 shrink-0" />
          <div class="space-y-1">
            <p class="font-medium">{{ errorMessage }}</p>
            <ul v-if="Object.keys(fieldErrors).length > 0" class="list-disc pl-4">
              <li v-for="(msg, field) in fieldErrors" :key="field">{{ field }}: {{ msg }}</li>
            </ul>
          </div>
        </div>

        <!-- Login Form -->
        <form v-if="activeTab === 'login'" class="mt-5 space-y-4" @submit.prevent="handleLogin">
          <div>
            <label class="mb-1.5 block text-xs font-medium text-slate-700 dark:text-slate-300">
              工作邮箱
            </label>
            <input
              v-model="loginForm.email"
              type="email"
              required
              autocomplete="email"
              class="input-field"
              placeholder="name@company.com"
            />
          </div>

          <div>
            <label class="mb-1.5 block text-xs font-medium text-slate-700 dark:text-slate-300">
              密码
            </label>
            <div class="relative">
              <input
                v-model="loginForm.password"
                :type="showLoginPassword ? 'text' : 'password'"
                required
                autocomplete="current-password"
                class="input-field pr-11"
                placeholder="请输入账号密码"
                data-testid="login-password-input"
              />
              <button
                type="button"
                class="absolute right-1.5 top-1/2 flex h-8 w-8 -translate-y-1/2 items-center justify-center rounded-full text-slate-500 transition-all duration-150 hover:bg-slate-200/70 hover:text-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500/40 active:scale-90 dark:text-slate-400 dark:hover:bg-slate-700/70 dark:hover:text-slate-200"
                :aria-label="showLoginPassword ? '隐藏密码' : '显示密码'"
                :aria-pressed="showLoginPassword"
                :title="showLoginPassword ? '隐藏密码' : '显示密码'"
                data-testid="toggle-login-password"
                @click="showLoginPassword = !showLoginPassword"
              >
                <EyeOff v-if="showLoginPassword" class="h-4 w-4 transition-transform duration-150" />
                <Eye v-else class="h-4 w-4 transition-transform duration-150" />
              </button>
            </div>
          </div>

          <!-- Calm Render Cold-Start Wake-Up Status Banner -->
          <div
            v-if="backendWaking || retryStatusText"
            class="flex items-start gap-2.5 rounded-lg border border-indigo-200/90 bg-indigo-50/80 p-3 text-xs text-indigo-800 dark:border-indigo-500/30 dark:bg-indigo-950/35 dark:text-indigo-200"
            role="status"
            aria-live="polite"
            data-testid="cold-start-banner"
          >
            <CloudCog class="mt-0.5 h-4 w-4 shrink-0 animate-pulse text-indigo-600 dark:text-indigo-400" />
            <div class="space-y-1 leading-relaxed">
              <p v-if="backendWaking" class="font-medium">
                正在唤醒云端演示后端（Render 免费实例休眠唤醒约需 40–90 秒），已等待 {{ wakingElapsedSec }}s，就绪后自动恢复…
              </p>
              <p v-if="retryStatusText" class="text-[11px] font-medium text-indigo-700 dark:text-indigo-300" data-testid="retry-status-text">
                {{ retryStatusText }}
              </p>
            </div>
          </div>

          <button type="submit" class="btn-primary w-full py-2.5" :disabled="isBusy">
            <Loader2 v-if="isBusy" class="h-4 w-4 animate-spin" />
            {{ retryStatusText ? '正在等待后端唤醒并重试...' : '登录工作区' }}
          </button>
        </form>

        <!-- Register Form -->
        <form v-else class="mt-5 space-y-3.5" @submit.prevent="handleRegister">
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
              企业 / 工作区名称
            </label>
            <input
              v-model="registerForm.workspaceName"
              type="text"
              required
              class="input-field"
              placeholder="例如：星辰智联科技有限公司"
            />
          </div>

          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
              管理员姓名
            </label>
            <input
              v-model="registerForm.fullName"
              type="text"
              required
              class="input-field"
              placeholder="张明"
            />
          </div>

          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
              管理员邮箱
            </label>
            <input
              v-model="registerForm.email"
              type="email"
              required
              autocomplete="email"
              class="input-field"
              placeholder="admin@company.com"
            />
          </div>

          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
              设置密码（至少 8 位）
            </label>
            <div class="relative">
              <input
                v-model="registerForm.password"
                :type="showRegisterPassword ? 'text' : 'password'"
                required
                minlength="8"
                autocomplete="new-password"
                class="input-field pr-11"
                placeholder="请设置高强度密码"
                data-testid="register-password-input"
              />
              <button
                type="button"
                class="absolute right-1.5 top-1/2 flex h-8 w-8 -translate-y-1/2 items-center justify-center rounded-full text-slate-500 transition-all duration-150 hover:bg-slate-200/70 hover:text-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500/40 active:scale-90 dark:text-slate-400 dark:hover:bg-slate-700/70 dark:hover:text-slate-200"
                :aria-label="showRegisterPassword ? '隐藏密码' : '显示密码'"
                :aria-pressed="showRegisterPassword"
                :title="showRegisterPassword ? '隐藏密码' : '显示密码'"
                data-testid="toggle-register-password"
                @click="showRegisterPassword = !showRegisterPassword"
              >
                <EyeOff v-if="showRegisterPassword" class="h-4 w-4 transition-transform duration-150" />
                <Eye v-else class="h-4 w-4 transition-transform duration-150" />
              </button>
            </div>
          </div>

          <!-- Calm Render Cold-Start Wake-Up Status Banner -->
          <div
            v-if="backendWaking || retryStatusText"
            class="flex items-start gap-2.5 rounded-lg border border-indigo-200/90 bg-indigo-50/80 p-3 text-xs text-indigo-800 dark:border-indigo-500/30 dark:bg-indigo-950/35 dark:text-indigo-200"
            role="status"
            aria-live="polite"
            data-testid="cold-start-banner"
          >
            <CloudCog class="mt-0.5 h-4 w-4 shrink-0 animate-pulse text-indigo-600 dark:text-indigo-400" />
            <div class="space-y-1 leading-relaxed">
              <p v-if="backendWaking" class="font-medium">
                正在唤醒云端演示后端（Render 免费实例休眠唤醒约需 40–90 秒），已等待 {{ wakingElapsedSec }}s，就绪后自动恢复…
              </p>
              <p v-if="retryStatusText" class="text-[11px] font-medium text-indigo-700 dark:text-indigo-300" data-testid="retry-status-text">
                {{ retryStatusText }}
              </p>
            </div>
          </div>

          <button type="submit" class="btn-primary w-full py-2.5" :disabled="isBusy">
            <Loader2 v-if="isBusy" class="h-4 w-4 animate-spin" />
            {{ retryStatusText ? '正在等待后端唤醒并重试...' : '创建企业工作区并登录' }}
          </button>
        </form>
      </div>

      <!-- Dynamic Demo Workspace Panel (strictly driven by GET /api/v1/auth/demo-status) -->
      <div
        v-if="auth.demoStatus?.enabled"
        class="mt-4 rounded-xl border border-indigo-200/80 bg-indigo-50/60 p-4 dark:border-indigo-500/25 dark:bg-indigo-950/20"
        data-testid="demo-status-panel"
      >
        <div class="flex items-center gap-2 text-xs font-semibold text-indigo-800 dark:text-indigo-300">
          <Users class="h-4 w-4" />
          <span>
            演示工作区已启用：{{ auth.demoStatus.workspaceName || 'Demo Workspace' }}
          </span>
        </div>

        <p
          v-if="auth.demoStatus.message || auth.demoStatus.passwordHint"
          class="mt-1.5 flex items-start gap-1.5 text-[11px] text-indigo-700/90 dark:text-indigo-300/90"
        >
          <Info class="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span>{{ auth.demoStatus.message || auth.demoStatus.passwordHint }}</span>
        </p>
        <p
          v-else-if="auth.demoStatus.accounts?.some((a) => a.demoPassword)"
          class="mt-1.5 flex items-start gap-1.5 text-[11px] text-indigo-700/90 dark:text-indigo-300/90"
        >
          <Info class="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span>点击下方任意演示角色卡片，即可自动填入邮箱与密码并登录体验。</span>
        </p>

        <div v-if="auth.demoStatus.accounts?.length" class="mt-3 space-y-1.5">
          <button
            v-for="acc in auth.demoStatus.accounts"
            :key="acc.email"
            type="button"
            class="flex w-full items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-xs transition-all"
            :class="
              acc.role === 'GLOBAL_ADMIN'
                ? 'border-violet-300 bg-violet-50/75 shadow-subtle hover:border-violet-500 hover:bg-violet-50 dark:border-violet-500/45 dark:bg-violet-950/35 dark:hover:border-violet-400'
                : 'border-indigo-200/80 bg-white/90 hover:border-indigo-400 hover:bg-white dark:border-indigo-500/25 dark:bg-[#141822] dark:hover:border-indigo-400'
            "
            :data-testid="`demo-account-${acc.role.toLowerCase()}`"
            @click="selectDemoAccount(acc)"
          >
            <div class="min-w-0">
              <div class="flex items-center gap-1.5">
                <Globe
                  v-if="acc.role === 'GLOBAL_ADMIN'"
                  class="h-3.5 w-3.5 shrink-0 text-violet-600 dark:text-violet-300"
                />
                <p class="truncate font-mono text-[11px] font-medium text-slate-900 dark:text-slate-100">
                  {{ acc.email }}
                </p>
              </div>
              <p class="mt-0.5 text-[10px] text-slate-500 dark:text-slate-400">
                {{ acc.displayName || departmentLabel(acc.department) }}
              </p>
            </div>
            <span
              class="shrink-0 whitespace-nowrap rounded px-2 py-0.5 font-mono text-[10px] font-semibold"
              :class="
                acc.role === 'GLOBAL_ADMIN'
                  ? 'bg-violet-600 text-white shadow-sm dark:bg-violet-500 dark:text-white'
                  : 'bg-indigo-100 text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300'
              "
            >
              {{
                acc.role === 'GLOBAL_ADMIN'
                  ? 'GLOBAL_ADMIN · 全平台 12 家企业'
                  : `${acc.role} · ${acc.department}`
              }}
            </span>
          </button>
        </div>
      </div>

      <!-- Subtle loading hint while waking up before demo accounts load -->
      <div
        v-else-if="backendWaking"
        class="mt-4 flex items-center justify-center gap-2 rounded-xl border border-dashed border-indigo-200/80 bg-white/60 px-4 py-3 text-xs text-slate-500 dark:border-indigo-500/25 dark:bg-[#11141c]/60 dark:text-slate-400"
      >
        <Loader2 class="h-3.5 w-3.5 animate-spin text-indigo-500" />
        <span>演示工作区账号卡片将在云端后端唤醒后自动显示…</span>
      </div>
    </div>
  </div>
</template>
