<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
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
  Moon
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { useToastStore } from '@/stores/toast'
import { ApiError } from '@/api/client'
import { departmentLabel } from '@/utils/format'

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

const redirectTarget = computed(() => {
  const r = route.query.redirect
  return typeof r === 'string' && r.startsWith('/') ? r : '/dashboard'
})

function switchTab(tab: 'login' | 'register') {
  activeTab.value = tab
  errorMessage.value = null
  fieldErrors.value = {}
}

function selectDemoEmail(email: string) {
  switchTab('login')
  loginForm.email = email
}

async function handleLogin() {
  errorMessage.value = null
  fieldErrors.value = {}
  if (!loginForm.email.trim() || !loginForm.password) {
    errorMessage.value = '请输入邮箱和密码'
    return
  }
  try {
    await auth.login({
      email: loginForm.email.trim(),
      password: loginForm.password
    })
    toast.success('登录成功', `欢迎回来，${auth.user?.fullName || ''}`)
    await router.push(redirectTarget.value)
  } catch (err) {
    if (err instanceof ApiError) {
      errorMessage.value = err.message
      fieldErrors.value = err.validationErrors || {}
    } else {
      errorMessage.value = err instanceof Error ? err.message : '登录失败，请检查网络或服务状态'
    }
  }
}

async function handleRegister() {
  errorMessage.value = null
  fieldErrors.value = {}
  if (
    !registerForm.workspaceName.trim() ||
    !registerForm.fullName.trim() ||
    !registerForm.email.trim() ||
    registerForm.password.length < 8
  ) {
    errorMessage.value = '请填写完整信息，密码至少 8 位字符'
    return
  }
  try {
    await auth.register({
      workspaceName: registerForm.workspaceName.trim(),
      fullName: registerForm.fullName.trim(),
      email: registerForm.email.trim(),
      password: registerForm.password
    })
    toast.success('工作区创建成功', `已初始化企业工作区 ${registerForm.workspaceName}`)
    await router.push('/dashboard')
  } catch (err) {
    if (err instanceof ApiError) {
      errorMessage.value = err.message
      fieldErrors.value = err.validationErrors || {}
    } else {
      errorMessage.value = err instanceof Error ? err.message : '注册失败，请重试'
    }
  }
}

onMounted(() => {
  void auth.fetchDemoStatus()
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
            <input
              v-model="loginForm.password"
              type="password"
              required
              autocomplete="current-password"
              class="input-field"
              placeholder="请输入账号密码"
            />
          </div>

          <button type="submit" class="btn-primary w-full py-2.5" :disabled="auth.loading">
            <Loader2 v-if="auth.loading" class="h-4 w-4 animate-spin" />
            登录工作区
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
            <input
              v-model="registerForm.password"
              type="password"
              required
              minlength="8"
              autocomplete="new-password"
              class="input-field"
              placeholder="请设置高强度密码"
            />
          </div>

          <button type="submit" class="btn-primary w-full py-2.5" :disabled="auth.loading">
            <Loader2 v-if="auth.loading" class="h-4 w-4 animate-spin" />
            创建企业工作区并登录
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

        <div v-if="auth.demoStatus.accounts?.length" class="mt-3 space-y-1.5">
          <button
            v-for="acc in auth.demoStatus.accounts"
            :key="acc.email"
            type="button"
            class="flex w-full items-center justify-between rounded-lg border border-indigo-200/80 bg-white/90 px-3 py-2 text-left text-xs transition-colors hover:border-indigo-400 hover:bg-white dark:border-indigo-500/25 dark:bg-[#141822] dark:hover:border-indigo-400"
            @click="selectDemoEmail(acc.email)"
          >
            <div class="min-w-0">
              <p class="truncate font-mono text-[11px] font-medium text-slate-900 dark:text-slate-100">
                {{ acc.email }}
              </p>
              <p class="text-[10px] text-slate-500 dark:text-slate-400">
                {{ acc.displayName || departmentLabel(acc.department) }}
              </p>
            </div>
            <span
              class="shrink-0 rounded bg-indigo-100 px-1.5 py-0.5 font-mono text-[10px] font-semibold text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
            >
              {{ acc.role }} · {{ acc.department }}
            </span>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
