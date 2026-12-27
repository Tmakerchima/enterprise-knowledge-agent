<script setup lang="ts">
// 引入 Vue 的挂载钩子、响应式对象和变量
import { onMounted, reactive, ref } from 'vue'
// 引入企业、成员、加人、芯片、太阳月亮、对勾、加载、刷新、盾牌和关闭图标
import {
  Building2,
  Users,
  UserPlus,
  Cpu,
  Sun,
  Moon,
  CheckCircle2,
  Loader2,
  RefreshCw,
  ShieldCheck,
  X
} from 'lucide-vue-next'
// 引入用量、评测和成员管理后端接口
import { adminApi, workspaceApi } from '@/api/endpoints'
// 引入认证与健康状态仓库
import { useAuthStore } from '@/stores/auth'
// 引入主题切换仓库
import { useThemeStore } from '@/stores/theme'
// 引入轻提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入统一状态徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入部门、评测、角色、用量、成员和工作区类型
import type {
  Department,
  EvaluationSummary,
  Role,
  UsageSummary,
  UserProfile,
  WorkspaceSummary
} from '@/types/api'
// 引入部门翻译、花费和时间格式化工具
import { departmentLabel, formatCostUsd, formatDateTime } from '@/utils/format'

// 拿到登录用户信息仓库
const auth = useAuthStore()
// 拿到浅深色主题仓库
const theme = useThemeStore()
// 拿到消息提示仓库
const toast = useToastStore()

// 当前工作区概况
const workspace = ref<WorkspaceSummary | null>(null)
// 当前可见的工作区成员清单
const users = ref<UserProfile[]>([])
// 管理员可见的模型 Token 用量统计
const usage = ref<UsageSummary | null>(null)
// 管理员运行 RAG 安全评测后的结果报告
const evaluation = ref<EvaluationSummary | null>(null)
// 页面刷新中标记
const loading = ref(false)
// 评测运行中标记
const evalLoading = ref(false)
// 正在更新权限的成员 ID
const updatingUserId = ref<string | null>(null)

// 控制“添加成员”弹窗开关
const showAddModal = ref(false)
// 正在提交创建成员请求
const creatingUser = ref(false)
// 添加成员表单的输入值
const newUser = reactive({
  fullName: '',
  email: '',
  password: '',
  role: 'MEMBER' as Role,
  department: 'GENERAL' as Department
})

// 企业支持配置的 6 个标准部门枚举
const departments: Department[] = [
  'GENERAL',
  'FINANCE',
  'HR',
  'LEGAL',
  'SUPPORT',
  'ENGINEERING'
]

// 并行加载健康状态、工作区信息、成员列表和（管理员专属）模型用量
async function loadSettings() {
  loading.value = true
  try {
    const tasks: Promise<unknown>[] = [
      auth.fetchHealth(),
      workspaceApi.getWorkspace().then((w) => (workspace.value = w)),
      workspaceApi.listUsers().then((list) => (users.value = list))
    ]
    if (auth.isAdmin) {
      tasks.push(
        adminApi
          .usage()
          .then((u) => (usage.value = u))
          .catch(() => (usage.value = null))
      )
    }
    await Promise.allSettled(tasks)
  } finally {
    loading.value = false
  }
}

// 管理员创建新企业成员并立即插进列表
async function handleCreateUser() {
  if (!newUser.fullName.trim() || !newUser.email.trim() || newUser.password.length < 8) {
    toast.warning('请填写完整成员信息（密码不少于 8 位）')
    return
  }
  creatingUser.value = true
  try {
    const created = await workspaceApi.createUser({
      fullName: newUser.fullName.trim(),
      email: newUser.email.trim(),
      password: newUser.password,
      role: newUser.role,
      department: newUser.department
    })
    users.value.push(created)
    toast.success('成员添加成功', `${created.fullName} (${created.role})`)
    showAddModal.value = false
    // 清空表单方便下次添加
    newUser.fullName = ''
    newUser.email = ''
    newUser.password = ''
    newUser.role = 'MEMBER'
    newUser.department = 'GENERAL'
  } catch (err) {
    toast.error('添加成员失败', err instanceof Error ? err.message : undefined)
  } finally {
    creatingUser.value = false
  }
}

// 管理员修改某个成员的角色、部门或启用停用状态
async function updateUserField(
  u: UserProfile,
  patch: { role?: Role; department?: Department; active?: boolean }
) {
  updatingUserId.value = u.id
  try {
    const updated = await workspaceApi.updateUser(u.id, patch)
    const idx = users.value.findIndex((item) => item.id === u.id)
    if (idx >= 0) users.value[idx] = updated
    toast.success('成员权限已更新', `${updated.fullName} · ${updated.role}`)
  } catch (err) {
    toast.error('更新成员失败', err instanceof Error ? err.message : undefined)
  } finally {
    updatingUserId.value = null
  }
}

// 触发后端实时运行 18 条 RAG 准确率与防越权安全评测
async function runEvaluation() {
  evalLoading.value = true
  try {
    evaluation.value = await adminApi.evaluation()
    toast.success('RAG 评测已完成', `通过 ${evaluation.value.passedCases}/${evaluation.value.totalCases} 用例`)
  } catch (err) {
    toast.error('获取评测结果失败', err instanceof Error ? err.message : undefined)
  } finally {
    evalLoading.value = false
  }
}

// 页面打开自动加载设置项
onMounted(() => {
  void loadSettings()
})
</script>

<template>
  <!-- 宽裕留白的系统设置页，模块化清晰分区 -->
  <div class="mx-auto max-w-5xl space-y-6 p-5 sm:p-8">
    <!-- 工作区概览卡 -->
    <div class="card p-5">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex items-center gap-3">
          <div
            class="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
          >
            <Building2 class="h-5 w-5" />
          </div>
          <div>
            <h2 class="text-base font-semibold text-slate-900 dark:text-white">
              {{ workspace?.name || auth.workspace?.name || '企业工作区' }}
            </h2>
            <p class="font-mono text-xs text-slate-400">
              {{ workspace?.slug || '—' }} · {{ workspace?.plan || 'ENTERPRISE' }}
            </p>
          </div>
        </div>
        <button type="button" class="btn-secondary !py-1.5 text-xs" :disabled="loading" @click="loadSettings">
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新
        </button>
      </div>

      <div class="mt-4 grid gap-3 sm:grid-cols-3">
        <div class="rounded-xl bg-[#fafbfc] p-3.5 dark:bg-[#0d1017]">
          <p class="text-[11px] text-slate-500">工作区成员</p>
          <p class="mt-1 font-mono text-lg font-bold text-slate-900 dark:text-white">
            {{ workspace?.memberCount ?? users.length }}
          </p>
        </div>
        <div class="rounded-xl bg-[#fafbfc] p-3.5 dark:bg-[#0d1017]">
          <p class="text-[11px] text-slate-500">知识库文档</p>
          <p class="mt-1 font-mono text-lg font-bold text-slate-900 dark:text-white">
            {{ workspace?.documentCount ?? '—' }}
          </p>
        </div>
        <div class="rounded-xl bg-[#fafbfc] p-3.5 dark:bg-[#0d1017]">
          <p class="text-[11px] text-slate-500">创建时间</p>
          <p class="mt-1 font-mono text-xs font-medium text-slate-700 dark:text-slate-300">
            {{ formatDateTime(workspace?.createdAt) }}
          </p>
        </div>
      </div>
    </div>

    <!-- 成员与 RBAC 角色管理表 -->
    <div class="card overflow-hidden">
      <div
        class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200/70 px-5 py-4 dark:border-slate-800/80"
      >
        <div class="flex items-center gap-2">
          <Users class="h-4 w-4 text-indigo-500" />
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">成员与权限管理</h3>
        </div>
        <button
          v-if="auth.isAdmin"
          type="button"
          class="btn-primary !py-1.5 text-xs"
          @click="showAddModal = true"
        >
          <UserPlus class="h-3.5 w-3.5" />
          添加成员
        </button>
      </div>

      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/70 bg-[#fafbfc] text-[11px] font-medium text-slate-500 dark:border-slate-800 dark:bg-[#151a26]"
          >
            <tr>
              <th class="px-5 py-3">成员</th>
              <th v-if="auth.isGlobalAdmin" class="px-4 py-3">所属工作区</th>
              <th class="px-4 py-3">角色</th>
              <th class="px-4 py-3">部门</th>
              <th class="px-4 py-3">状态</th>
              <th class="px-5 py-3">加入时间</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/70">
            <tr v-for="u in users" :key="u.id" class="hover:bg-slate-50/70 dark:hover:bg-slate-800/25">
              <td class="px-5 py-3.5">
                <p class="font-medium text-slate-900 dark:text-slate-100">
                  {{ u.fullName }}
                  <span
                    v-if="u.id === auth.user?.id"
                    class="ml-1 rounded-md bg-indigo-50 px-1.5 py-0.5 text-[10px] text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
                  >
                    当前
                  </span>
                </p>
                <p class="font-mono text-[11px] text-slate-400">{{ u.email }}</p>
              </td>
              <td v-if="auth.isGlobalAdmin" class="px-4 py-3.5">
                <span class="rounded-md bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                  {{ u.workspaceName || workspace?.name || '—' }}
                </span>
              </td>
              <!-- 严格权限防越权：非全球管理员看不到 GLOBAL_ADMIN 选项也不能修改全球管理员 -->
              <td class="px-4 py-3.5">
                <select
                  v-if="auth.isAdmin && u.id !== auth.user?.id && (auth.isGlobalAdmin || u.role !== 'GLOBAL_ADMIN')"
                  :value="u.role"
                  class="input-field !w-36 !py-1 text-xs"
                  :disabled="updatingUserId === u.id"
                  data-testid="user-role-select"
                  @change="updateUserField(u, { role: ($event.target as HTMLSelectElement).value as Role })"
                >
                  <option v-if="auth.isGlobalAdmin" value="GLOBAL_ADMIN">GLOBAL_ADMIN</option>
                  <option value="ADMIN">ADMIN</option>
                  <option value="MEMBER">MEMBER</option>
                </select>
                <StatusBadge v-else kind="role" :value="u.role" />
              </td>
              <td class="px-4 py-3.5">
                <select
                  v-if="auth.isAdmin && (auth.isGlobalAdmin || u.role !== 'GLOBAL_ADMIN')"
                  :value="u.department"
                  class="input-field !w-36 !py-1 text-xs"
                  :disabled="updatingUserId === u.id"
                  @change="
                    updateUserField(u, {
                      department: ($event.target as HTMLSelectElement).value as Department
                    })
                  "
                >
                  <option v-for="d in departments" :key="d" :value="d">
                    {{ departmentLabel(d) }}
                  </option>
                </select>
                <span v-else class="text-slate-600 dark:text-slate-300">
                  {{ departmentLabel(u.department) }}
                </span>
              </td>
              <td class="px-4 py-3.5">
                <button
                  v-if="auth.isAdmin && u.id !== auth.user?.id && (auth.isGlobalAdmin || u.role !== 'GLOBAL_ADMIN')"
                  type="button"
                  class="badge cursor-pointer"
                  :class="
                    u.active
                      ? 'bg-emerald-50/80 text-emerald-700 ring-emerald-600/15 dark:bg-emerald-500/10 dark:text-emerald-300'
                      : 'bg-slate-100 text-slate-500 ring-slate-400/20 dark:bg-slate-800 dark:text-slate-400'
                  "
                  :disabled="updatingUserId === u.id"
                  @click="updateUserField(u, { active: !u.active })"
                >
                  {{ u.active ? '已启用' : '已停用' }}
                </button>
                <span
                  v-else
                  class="badge bg-emerald-50/80 text-emerald-700 ring-emerald-600/15 dark:bg-emerald-500/10 dark:text-emerald-300"
                >
                  {{ u.active ? '已启用' : '已停用' }}
                </span>
              </td>
              <td class="px-5 py-3.5 font-mono text-[11px] text-slate-400">
                {{ formatDateTime(u.createdAt) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 下方两栏：AI 模型引擎状态 + 浅深色主题偏好 -->
    <div class="grid gap-6 lg:grid-cols-3">
      <!-- AI 模型、向量模式与 RAG 评测卡 -->
      <div class="card p-5 lg:col-span-2">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <Cpu class="h-4 w-4 text-indigo-500" />
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">AI 引擎与评测状态</h3>
          </div>
          <button
            v-if="auth.isAdmin"
            type="button"
            class="btn-secondary !py-1 text-xs"
            :disabled="evalLoading"
            @click="runEvaluation"
          >
            <Loader2 v-if="evalLoading" class="h-3.5 w-3.5 animate-spin" />
            <ShieldCheck v-else class="h-3.5 w-3.5" />
            运行 18 项 RAG 评测
          </button>
        </div>

        <div class="mt-4 grid gap-3 sm:grid-cols-2">
          <div class="rounded-xl bg-[#fafbfc] p-3.5 dark:bg-[#0d1017]">
            <p class="text-[11px] text-slate-500">AI 模型与接入方式</p>
            <p class="mt-1 font-mono text-sm font-semibold text-slate-900 dark:text-white">
              {{
                auth.health?.aiConfigured && auth.health?.chatModel
                  ? auth.health.chatModel
                  : auth.health?.aiProvider || '—'
              }}
              <span
                class="ml-1.5 rounded-md px-1.5 py-0.5 text-[10px]"
                :class="
                  auth.health?.aiConfigured
                    ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300'
                    : 'bg-amber-100 text-amber-700 dark:bg-amber-500/20 dark:text-amber-300'
                "
              >
                {{ auth.health?.aiConfigured ? 'Live API' : 'Local Mode' }}
              </span>
            </p>
            <p v-if="auth.health?.embeddingProvider" class="mt-1 font-mono text-[10px] text-slate-400">
              Provider: {{ auth.health.aiProvider }} · Embedding: {{ auth.health.embeddingProvider }}
            </p>
          </div>
          <div class="rounded-xl bg-[#fafbfc] p-3.5 dark:bg-[#0d1017]">
            <p class="text-[11px] text-slate-500">数据库与向量存储</p>
            <p class="mt-1 font-mono text-sm font-semibold text-slate-900 dark:text-white">
              DB {{ auth.health?.database || '—' }} · {{ auth.health?.vectorStoreMode || '—' }}
            </p>
          </div>
        </div>

        <!-- 累计 Token 消耗明细 -->
        <div v-if="usage" class="mt-4 space-y-2 border-t border-slate-200/70 pt-4 dark:border-slate-800/80">
          <div class="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span class="font-medium text-slate-700 dark:text-slate-200">
              累计调用 {{ usage.requestCount }} 次
            </span>
            <span class="font-mono text-slate-500 dark:text-slate-300">
              {{ usage.totalTokens.toLocaleString() }} tokens · {{ formatCostUsd(usage.estimatedCostUsd) }}
            </span>
          </div>
          <div v-if="usage.byOperation?.length" class="grid gap-2 sm:grid-cols-2">
            <div
              v-for="op in usage.byOperation"
              :key="op.operation"
              class="flex items-center justify-between rounded-xl border border-slate-200/70 px-3 py-2 text-xs dark:border-slate-800"
            >
              <span class="font-mono font-medium">{{ op.operation }}</span>
              <span class="font-mono text-slate-400">
                {{ op.count }}次 · {{ op.totalTokens }} tok
              </span>
            </div>
          </div>
        </div>

        <!-- 在线评测结果快照 -->
        <div
          v-if="evaluation"
          class="mt-4 rounded-xl border border-emerald-200/80 bg-emerald-50/50 p-3.5 text-xs dark:border-emerald-900/60 dark:bg-emerald-950/20"
        >
          <div class="flex items-center justify-between font-semibold text-emerald-800 dark:text-emerald-300">
            <span>评测通过：{{ evaluation.passedCases }}/{{ evaluation.totalCases }}</span>
            <span class="font-mono">RBAC 泄露 {{ evaluation.rbacLeakCount }} · 跨租户泄露 {{ evaluation.crossTenantLeakCount }}</span>
          </div>
          <div class="mt-2 grid grid-cols-3 gap-2 font-mono text-[11px]">
            <div>准确率 {{ (evaluation.groundedAccuracy * 100).toFixed(1) }}%</div>
            <div>引用 {{ (evaluation.citationAccuracy * 100).toFixed(1) }}%</div>
            <div>拒答 {{ (evaluation.unanswerableRefusalRate * 100).toFixed(1) }}%</div>
          </div>
        </div>
      </div>

      <!-- 浅色 / 深色外观偏好卡片 -->
      <div class="card h-fit p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">外观主题</h3>
        <div class="mt-4 grid grid-cols-2 gap-3">
          <button
            type="button"
            class="flex flex-col items-center gap-2 rounded-xl border p-4 text-xs font-medium transition-colors"
            :class="
              theme.mode === 'light'
                ? 'border-indigo-500 bg-indigo-50/40 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
                : 'border-slate-200 hover:border-slate-300 dark:border-slate-800'
            "
            @click="theme.applyTheme('light')"
          >
            <Sun class="h-5 w-5" />
            <span>浅色模式</span>
            <CheckCircle2 v-if="theme.mode === 'light'" class="h-3.5 w-3.5 text-indigo-600" />
          </button>

          <button
            type="button"
            class="flex flex-col items-center gap-2 rounded-xl border p-4 text-xs font-medium transition-colors"
            :class="
              theme.mode === 'dark'
                ? 'border-indigo-500 bg-indigo-50/40 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
                : 'border-slate-200 hover:border-slate-300 dark:border-slate-800'
            "
            @click="theme.applyTheme('dark')"
          >
            <Moon class="h-5 w-5" />
            <span>深色模式</span>
            <CheckCircle2 v-if="theme.mode === 'dark'" class="h-3.5 w-3.5 text-indigo-400" />
          </button>
        </div>
      </div>
    </div>

    <!-- 添加成员弹窗 -->
    <div
      v-if="showAddModal"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/45 p-4 backdrop-blur-xs"
      @click.self="showAddModal = false"
    >
      <div class="card w-full max-w-md p-6">
        <div class="flex items-center justify-between">
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">添加工作区成员</h3>
          <button type="button" class="btn-ghost !p-1" @click="showAddModal = false">
            <X class="h-4 w-4" />
          </button>
        </div>

        <form class="mt-4 space-y-3" @submit.prevent="handleCreateUser">
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">姓名</label>
            <input v-model="newUser.fullName" type="text" required class="input-field" placeholder="李华" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">工作邮箱</label>
            <input v-model="newUser.email" type="email" required class="input-field" placeholder="lihua@company.com" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">初始密码（至少 8 位）</label>
            <input v-model="newUser.password" type="password" required minlength="8" class="input-field" />
          </div>
          <div class="grid grid-cols-2 gap-3">
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">角色</label>
              <select v-model="newUser.role" class="input-field" data-testid="create-user-role-select">
                <option value="MEMBER">MEMBER</option>
                <option value="ADMIN">ADMIN</option>
                <option v-if="auth.isGlobalAdmin" value="GLOBAL_ADMIN">GLOBAL_ADMIN</option>
              </select>
            </div>
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">部门</label>
              <select v-model="newUser.department" class="input-field">
                <option v-for="d in departments" :key="d" :value="d">{{ departmentLabel(d) }}</option>
              </select>
            </div>
          </div>

          <div class="flex justify-end gap-2 pt-2">
            <button type="button" class="btn-secondary text-xs" @click="showAddModal = false">取消</button>
            <button type="submit" class="btn-primary text-xs" :disabled="creatingUser">
              <Loader2 v-if="creatingUser" class="h-3.5 w-3.5 animate-spin" />
              创建成员
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>
