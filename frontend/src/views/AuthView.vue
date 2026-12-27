<script setup lang="ts">
// 引入 Vue 的计算属性、挂载与卸载钩子、响应式对象和变量
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
// 引入路由读取和页面跳转工具
import { useRoute, useRouter } from 'vue-router'
// 引入登录页需要的简洁线性图标（含谷歌风密码眼睛图标）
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
// 引入后端健康检查接口
import { healthApi } from '@/api/endpoints'
// 引入登录状态与演示账号仓库
import { useAuthStore } from '@/stores/auth'
// 引入浅色/深色主题仓库
import { useThemeStore } from '@/stores/theme'
// 引入轻提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入结构化后端错误类
import { ApiError } from '@/api/client'
// 引入演示账号信息的数据结构类型
import type { DemoAccountInfo } from '@/types/api'
// 引入部门英文转中文小工具
import { departmentLabel } from '@/utils/format'
// 引入云端免费实例冷启动判断与自动重试辅助工具
import {
  COLD_START_MAX_AUTH_RETRIES,
  COLD_START_POLL_INTERVAL_MS,
  COLD_START_RETRY_DELAY_MS,
  COLD_START_SLOW_THRESHOLD_MS,
  isTransientColdStartError,
  withColdStartRetry
} from '@/utils/coldStart'

// 读取当前网址参数（例如 ?tab=register 或 ?redirect=/chat）
const route = useRoute()
// 拿到路由跳转遥控器
const router = useRouter()
// 拿到认证仓库
const auth = useAuthStore()
// 拿到主题切换仓库
const theme = useThemeStore()
// 拿到提示气泡仓库
const toast = useToastStore()

// 控制当前显示“账号登录”还是“创建企业工作区”页签
const activeTab = ref<'login' | 'register'>(
  route.query.tab === 'register' ? 'register' : 'login'
)

// 登录表单输入的邮箱和密码
const loginForm = reactive({
  email: '',
  password: ''
})

// 注册新企业工作区的表单数据
const registerForm = reactive({
  workspaceName: '',
  fullName: '',
  email: '',
  password: ''
})

// 顶部红框错误提示文字和按字段归类的校验错误
const errorMessage = ref<string | null>(null)
const fieldErrors = ref<Record<string, string>>({})
// 登录和注册密码框的“明文/星号”眼睛切换状态
const showLoginPassword = ref(false)
const showRegisterPassword = ref(false)

// Render 免费服务器休眠唤醒时的状态提示与倒计时秒数
const backendWaking = ref(false)
const backendReady = ref(false)
const wakingElapsedSec = ref(0)
const submitting = ref(false)
const retryStatusText = ref<string | null>(null)

// 用来记录组件是否已离开页面，以及所有需要清理的定时器句柄
let unmounted = false
let warmupStartedAt = 0
let slowThresholdTimer: ReturnType<typeof setTimeout> | null = null
let elapsedTicker: ReturnType<typeof setInterval> | null = null
let healthPollTimer: ReturnType<typeof setTimeout> | null = null
let probingHealth = false

// 按钮是否处于忙碌禁用态
const isBusy = computed(() => auth.loading || submitting.value)

// 登录成功后应该跳去的目标页面，默认去总览页
const redirectTarget = computed(() => {
  const r = route.query.redirect
  return typeof r === 'string' && r.startsWith('/') ? r : '/dashboard'
})

// 统一清理所有冷启动等待与轮询定时器，防止内存泄漏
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

// 进入“云端后端正在唤醒”状态，并每秒累加已等待秒数
function enterWakingState(force = false) {
  if (unmounted) return
  // 如果之前连通过但后来服务器又休眠了，强制重置成唤醒中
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
  // 启动每秒刷新一次“已等待 Xs”的时钟
  if (!elapsedTicker) {
    elapsedTicker = setInterval(() => {
      if (unmounted) return
      wakingElapsedSec.value = Math.max(1, Math.floor((Date.now() - warmupStartedAt) / 1000))
    }, 1000)
  }
}

// 每隔 4 秒悄悄探一次 /api/health，看后端醒了没有
function scheduleNextHealthPoll() {
  if (unmounted || backendReady.value || healthPollTimer) return
  healthPollTimer = setTimeout(() => {
    healthPollTimer = null
    void probeBackendHealth()
  }, COLD_START_POLL_INTERVAL_MS)
}

// 发一次健康探针：后端就绪后立刻关掉唤醒提示并拉取 4 张演示账号卡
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
      // 后端刚醒时如果还没拿到演示账号卡片，立刻补拉一次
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

// 页面刚打开时立刻预热云端后端：超过 2.5 秒没回就展示温和唤醒提示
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

// 切换“账号登录”和“创建企业工作区”页签时清空旧错误并隐藏密码明文
function switchTab(tab: 'login' | 'register') {
  activeTab.value = tab
  errorMessage.value = null
  fieldErrors.value = {}
  showLoginPassword.value = false
  showRegisterPassword.value = false
}

// 点击下方任意一张演示账号卡片：一键自动填入邮箱和密码（覆盖浏览器旧密码）
function selectDemoAccount(acc: DemoAccountInfo) {
  // 切回登录页签并清空错误提示
  switchTab('login')
  // 填入演示邮箱
  loginForm.email = acc.email
  // 填入演示密码（直接覆盖 Chrome 误填的旧密码）
  loginForm.password = acc.demoPassword || ''
  // 弹出温和轻提示告知用户可直接点登录
  if (acc.demoPassword) {
    toast.info('已自动填入账号与密码，可直接点击登录', acc.email)
  } else {
    toast.info('已填入演示账号邮箱，请输入密码后登录', acc.email)
  }
}

// 提交登录请求（遇到云端冷启动瞬断会自动等 4 秒悄悄重试最多 2 次）
async function handleLogin() {
  errorMessage.value = null
  fieldErrors.value = {}
  retryStatusText.value = null
  // 基础非空校验
  if (!loginForm.email.trim() || !loginForm.password) {
    errorMessage.value = '请输入邮箱和密码'
    return
  }

  submitting.value = true
  // 如果登录超过 2.5 秒还没回包，把冷启动唤醒提示显示出来安抚用户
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
    // 登录成功后清理唤醒提示并进入工作台
    backendReady.value = true
    backendWaking.value = false
    retryStatusText.value = null
    clearWarmupTimers()
    toast.success('登录成功', `欢迎回来，${auth.user?.fullName || ''}`)
    await router.push(redirectTarget.value)
  } catch (err) {
    // 区分“服务器还在冷启动”和“账号密码真的填错了”两种情况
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

// 提交创建新企业工作区请求（同样自带云端冷启动自动重试保护）
async function handleRegister() {
  errorMessage.value = null
  fieldErrors.value = {}
  retryStatusText.value = null
  // 检查必填项和密码最短 8 位要求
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
    toast.success('工作区创建成功', registerForm.workspaceName)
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

// 页面打开立刻启动预热探测
onMounted(() => {
  startBackendWarmup()
})

// 离开页面时标记已卸载并停止所有计时器
onUnmounted(() => {
  unmounted = true
  clearWarmupTimers()
})
</script>

<template>
  <!-- 极简柔和的全屏居中认证页 -->
  <div class="flex min-h-screen flex-col bg-[#fafbfc] dark:bg-[#0d1017]">
    <!-- 顶部安静返回与主题切换栏 -->
    <div class="flex items-center justify-between px-5 py-4 sm:px-8">
      <RouterLink to="/" class="btn-ghost text-xs">
        <ArrowLeft class="h-3.5 w-3.5" />
        返回首页
      </RouterLink>
      <button type="button" class="btn-ghost !p-2" @click="theme.toggle()">
        <Sun v-if="theme.mode === 'dark'" class="h-4 w-4 text-amber-400" />
        <Moon v-else class="h-4 w-4" />
      </button>
    </div>

    <!-- 中央专注登录与演示账号区域 -->
    <div class="mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-4 pb-12">
      <!-- 简洁品牌标题 -->
      <div class="mb-7 text-center">
        <div
          class="mx-auto flex h-11 w-11 items-center justify-center rounded-2xl bg-indigo-600 text-white dark:bg-indigo-500"
        >
          <Sparkles class="h-5 w-5" />
        </div>
        <h1 class="mt-4 text-xl font-semibold tracking-tight text-slate-900 dark:text-white">
          Enterprise Knowledge Agent
        </h1>
        <p class="mt-1 text-xs text-slate-500 dark:text-slate-400">
          登录企业工作区，或一键体验演示空间
        </p>
      </div>

      <!-- 主登录 / 注册白卡 -->
      <div class="card p-6">
        <!-- 登录 / 创建工作区双页签切换 -->
        <div class="grid grid-cols-2 rounded-xl bg-slate-100/90 p-1 dark:bg-slate-800/80">
          <button
            type="button"
            class="flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-medium transition-colors"
            :class="
              activeTab === 'login'
                ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
            "
            @click="switchTab('login')"
          >
            <LogIn class="h-3.5 w-3.5" />
            账号登录
          </button>
          <button
            type="button"
            class="flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-medium transition-colors"
            :class="
              activeTab === 'register'
                ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
                : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
            "
            @click="switchTab('register')"
          >
            <Building2 class="h-3.5 w-3.5" />
            创建企业工作区
          </button>
        </div>

        <!-- 表单错误提示框 -->
        <div
          v-if="errorMessage"
          class="mt-4 flex items-start gap-2 rounded-xl border border-rose-200/80 bg-rose-50/80 p-3 text-xs text-rose-700 dark:border-rose-900/60 dark:bg-rose-950/35 dark:text-rose-300"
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

        <!-- 登录表单与注册表单二选一展示 -->
        <form v-if="activeTab === 'login'" class="mt-5 space-y-4" @submit.prevent="handleLogin">
          <!-- 登录邮箱输入框 -->
          <div>
            <label class="mb-1.5 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 登录密码输入框（带谷歌风格圆角小眼睛显隐按钮） -->
          <div>
            <label class="mb-1.5 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 云端冷启动温和提示横幅 -->
          <div
            v-if="backendWaking || retryStatusText"
            class="flex items-start gap-2.5 rounded-xl border border-indigo-200/80 bg-indigo-50/70 p-3 text-xs text-indigo-800 dark:border-indigo-500/30 dark:bg-indigo-950/30 dark:text-indigo-200"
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

          <!-- 登录提交主按钮 -->
          <button type="submit" class="btn-primary w-full py-2.5" :disabled="isBusy">
            <Loader2 v-if="isBusy" class="h-4 w-4 animate-spin" />
            {{ retryStatusText ? '正在等待后端唤醒并重试...' : '登录工作区' }}
          </button>
        </form>
        <form v-else class="mt-5 space-y-3.5" @submit.prevent="handleRegister">
          <!-- 企业名称输入框 -->
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 管理员姓名输入框 -->
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 管理员邮箱输入框 -->
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 注册密码输入框（带谷歌风格圆角小眼睛显隐按钮） -->
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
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

          <!-- 注册页签复用相同的云端冷启动温和提示 -->
          <div
            v-if="backendWaking || retryStatusText"
            class="flex items-start gap-2.5 rounded-xl border border-indigo-200/80 bg-indigo-50/70 p-3 text-xs text-indigo-800 dark:border-indigo-500/30 dark:bg-indigo-950/30 dark:text-indigo-200"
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

          <!-- 注册并登录主按钮 -->
          <button type="submit" class="btn-primary w-full py-2.5" :disabled="isBusy">
            <Loader2 v-if="isBusy" class="h-4 w-4 animate-spin" />
            {{ retryStatusText ? '正在等待后端唤醒并重试...' : '创建企业工作区并登录' }}
          </button>
        </form>
      </div>

      <!-- 动态演示工作区卡片（完全由后端 /auth/demo-status 驱动）；唤醒中则展示柔和加载提示 -->
      <div
        v-if="auth.demoStatus?.enabled"
        class="mt-5 rounded-2xl border border-slate-200/80 bg-white p-4 dark:border-slate-800/80 dark:bg-[#131722]"
        data-testid="demo-status-panel"
      >
        <div class="flex items-center gap-2 text-xs font-semibold text-slate-800 dark:text-slate-200">
          <Users class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
          <span>演示工作区：{{ auth.demoStatus.workspaceName || 'Demo Workspace' }}</span>
        </div>

        <!-- 展示后端文案或一键自动填充说明 -->
        <p
          v-if="auth.demoStatus.message || auth.demoStatus.passwordHint"
          class="mt-1.5 flex items-start gap-1.5 text-[11px] text-slate-500 dark:text-slate-400"
        >
          <Info class="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span>{{ auth.demoStatus.message || auth.demoStatus.passwordHint }}</span>
        </p>
        <p
          v-else-if="auth.demoStatus.accounts?.some((a) => a.demoPassword)"
          class="mt-1.5 flex items-start gap-1.5 text-[11px] text-slate-500 dark:text-slate-400"
        >
          <Info class="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span>点击任意角色卡片，即可自动填入邮箱与密码。</span>
        </p>

        <!-- 4 张点击自动填充的角色卡片 -->
        <div v-if="auth.demoStatus.accounts?.length" class="mt-3 space-y-2">
          <button
            v-for="acc in auth.demoStatus.accounts"
            :key="acc.email"
            type="button"
            class="flex w-full items-center justify-between gap-2 rounded-xl border px-3 py-2.5 text-left text-xs transition-colors"
            :class="
              acc.role === 'GLOBAL_ADMIN'
                ? 'border-violet-200 bg-violet-50/50 hover:border-violet-400 dark:border-violet-500/40 dark:bg-violet-950/25 dark:hover:border-violet-400'
                : 'border-slate-200/80 bg-[#fafbfc] hover:border-indigo-300 dark:border-slate-800 dark:bg-[#0d1017] dark:hover:border-indigo-500/40'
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
            <!-- 高对比度 GLOBAL_ADMIN 紫底白字徽章 vs 安静浅色普通角色徽章 -->
            <span
              class="shrink-0 whitespace-nowrap rounded-lg px-2 py-0.5 font-mono text-[10px] font-semibold"
              :class="
                acc.role === 'GLOBAL_ADMIN'
                  ? 'bg-violet-600 text-white shadow-sm dark:bg-violet-500 dark:text-white'
                  : 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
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
      <div
        v-else-if="backendWaking"
        class="mt-5 flex items-center justify-center gap-2 rounded-2xl border border-dashed border-slate-200 bg-white/70 px-4 py-3 text-xs text-slate-500 dark:border-slate-800 dark:bg-[#131722]/60 dark:text-slate-400"
      >
        <Loader2 class="h-3.5 w-3.5 animate-spin text-indigo-500" />
        <span>演示账号卡片将在云端后端唤醒后自动显示…</span>
      </div>
    </div>
  </div>
</template>
