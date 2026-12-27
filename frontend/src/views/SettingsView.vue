<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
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
import { adminApi, workspaceApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { useToastStore } from '@/stores/toast'
import StatusBadge from '@/components/StatusBadge.vue'
import type {
  Department,
  EvaluationSummary,
  Role,
  UsageSummary,
  UserProfile,
  WorkspaceSummary
} from '@/types/api'
import { departmentLabel, formatCostUsd, formatDateTime } from '@/utils/format'

const auth = useAuthStore()
const theme = useThemeStore()
const toast = useToastStore()

const workspace = ref<WorkspaceSummary | null>(null)
const users = ref<UserProfile[]>([])
const usage = ref<UsageSummary | null>(null)
const evaluation = ref<EvaluationSummary | null>(null)
const loading = ref(false)
const evalLoading = ref(false)
const updatingUserId = ref<string | null>(null)

const showAddModal = ref(false)
const creatingUser = ref(false)
const newUser = reactive({
  fullName: '',
  email: '',
  password: '',
  role: 'MEMBER' as Role,
  department: 'GENERAL' as Department
})

const departments: Department[] = [
  'GENERAL',
  'FINANCE',
  'HR',
  'LEGAL',
  'SUPPORT',
  'ENGINEERING'
]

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

async function updateUserField(
  u: UserProfile,
  patch: { role?: Role; department?: Department; active?: boolean }
) {
  updatingUserId.value = u.id
  try {
    const updated = await workspaceApi.updateUser(u.id, patch)
    const idx = users.value.findIndex((item) => item.id === u.id)
    if (idx >= 0) users.value[idx] = updated
    toast.success('成员权限已更新', `${updated.fullName} · ${updated.role} / ${updated.department}`)
  } catch (err) {
    toast.error('更新成员失败', err instanceof Error ? err.message : undefined)
  } finally {
    updatingUserId.value = null
  }
}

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

onMounted(() => {
  void loadSettings()
})
</script>

<template>
  <div class="mx-auto max-w-6xl space-y-6 p-4 sm:p-6">
    <!-- Workspace Overview -->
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
            <p class="font-mono text-xs text-slate-500">
              Slug: {{ workspace?.slug || '—' }} · Plan: {{ workspace?.plan || 'ENTERPRISE' }}
            </p>
          </div>
        </div>
        <button type="button" class="btn-secondary !py-1.5 text-xs" :disabled="loading" @click="loadSettings">
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新配置
        </button>
      </div>

      <div class="mt-4 grid gap-3 sm:grid-cols-3">
        <div class="rounded-lg bg-slate-50 p-3 dark:bg-[#0b0d12]">
          <p class="text-[11px] text-slate-500">工作区成员数</p>
          <p class="mt-1 font-mono text-lg font-bold text-slate-900 dark:text-white">
            {{ workspace?.memberCount ?? users.length }}
          </p>
        </div>
        <div class="rounded-lg bg-slate-50 p-3 dark:bg-[#0b0d12]">
          <p class="text-[11px] text-slate-500">知识库文档数</p>
          <p class="mt-1 font-mono text-lg font-bold text-slate-900 dark:text-white">
            {{ workspace?.documentCount ?? '—' }}
          </p>
        </div>
        <div class="rounded-lg bg-slate-50 p-3 dark:bg-[#0b0d12]">
          <p class="text-[11px] text-slate-500">创建时间</p>
          <p class="mt-1 font-mono text-xs font-medium text-slate-700 dark:text-slate-300">
            {{ formatDateTime(workspace?.createdAt) }}
          </p>
        </div>
      </div>
    </div>

    <!-- User & Role Management -->
    <div class="card overflow-hidden">
      <div
        class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200/80 px-5 py-3.5 dark:border-slate-800/80"
      >
        <div class="flex items-center gap-2">
          <Users class="h-4 w-4 text-indigo-500" />
          <div>
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">成员与 RBAC 部门权限管理</h3>
            <p class="text-xs text-slate-500">
              ADMIN 可管理工作区角色与部门（FINANCE 部门成员可访问财务密级文档，ADMIN 可访问全量文档及审批）。
            </p>
          </div>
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
            class="border-b border-slate-200/80 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-[#141822]"
          >
            <tr>
              <th class="px-5 py-3">成员姓名 / 邮箱</th>
              <th v-if="auth.isGlobalAdmin" class="px-4 py-3">所属工作区</th>
              <th class="px-4 py-3">系统角色</th>
              <th class="px-4 py-3">所属部门</th>
              <th class="px-4 py-3">账号状态</th>
              <th class="px-5 py-3">加入时间</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/80">
            <tr v-for="u in users" :key="u.id" class="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
              <td class="px-5 py-3">
                <p class="font-semibold text-slate-900 dark:text-slate-100">
                  {{ u.fullName }}
                  <span
                    v-if="u.id === auth.user?.id"
                    class="ml-1 rounded bg-indigo-100 px-1 py-0.5 text-[10px] text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
                  >
                    当前账号
                  </span>
                </p>
                <p class="font-mono text-[11px] text-slate-500">{{ u.email }}</p>
              </td>
              <td v-if="auth.isGlobalAdmin" class="px-4 py-3">
                <span class="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-700 dark:bg-slate-800 dark:text-slate-300">
                  {{ u.workspaceName || workspace?.name || '—' }}
                </span>
              </td>
              <td class="px-4 py-3">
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
              <td class="px-4 py-3">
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
              <td class="px-4 py-3">
                <button
                  v-if="auth.isAdmin && u.id !== auth.user?.id && (auth.isGlobalAdmin || u.role !== 'GLOBAL_ADMIN')"
                  type="button"
                  class="badge cursor-pointer"
                  :class="
                    u.active
                      ? 'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300'
                      : 'bg-slate-100 text-slate-500 ring-slate-400/20 dark:bg-slate-800 dark:text-slate-400'
                  "
                  :disabled="updatingUserId === u.id"
                  @click="updateUserField(u, { active: !u.active })"
                >
                  {{ u.active ? '已启用 Active' : '已停用 Disabled' }}
                </button>
                <span
                  v-else
                  class="badge bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300"
                >
                  {{ u.active ? 'Active' : 'Disabled' }}
                </span>
              </td>
              <td class="px-5 py-3 font-mono text-[11px] text-slate-500">
                {{ formatDateTime(u.createdAt) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- System & AI Status + Theme Preference -->
    <div class="grid gap-6 lg:grid-cols-3">
      <!-- AI & Vector Engine Status -->
      <div class="card p-5 lg:col-span-2">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <Cpu class="h-4 w-4 text-indigo-500" />
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">系统与 AI 引擎配置状态</h3>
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
            运行 RAG 安全与准确率评测
          </button>
        </div>

        <div class="mt-4 grid gap-3 sm:grid-cols-2">
          <div class="rounded-lg bg-slate-50 p-3 dark:bg-[#0b0d12]">
            <p class="text-[11px] text-slate-500">AI Provider / 活跃模型</p>
            <p class="mt-1 font-mono text-sm font-semibold text-slate-900 dark:text-white">
              {{
                auth.health?.aiConfigured && auth.health?.chatModel
                  ? auth.health.chatModel
                  : auth.health?.aiProvider || '—'
              }}
              <span
                class="ml-1.5 rounded px-1.5 py-0.5 text-[10px]"
                :class="
                  auth.health?.aiConfigured
                    ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300'
                    : 'bg-amber-100 text-amber-700 dark:bg-amber-500/20 dark:text-amber-300'
                "
              >
                {{ auth.health?.aiConfigured ? 'Live API' : 'Local / Test Mode' }}
              </span>
            </p>
            <p v-if="auth.health?.embeddingProvider" class="mt-0.5 font-mono text-[10px] text-slate-500">
              Provider: {{ auth.health.aiProvider }} · Embedding: {{ auth.health.embeddingProvider }}
            </p>
          </div>
          <div class="rounded-lg bg-slate-50 p-3 dark:bg-[#0b0d12]">
            <p class="text-[11px] text-slate-500">数据库与向量检索模式</p>
            <p class="mt-1 font-mono text-sm font-semibold text-slate-900 dark:text-white">
              DB {{ auth.health?.database || '—' }} · Vector {{ auth.health?.vectorStoreMode || '—' }}
            </p>
          </div>
        </div>

        <!-- Token Usage Breakdown -->
        <div v-if="usage" class="mt-4 space-y-2 border-t border-slate-200/80 pt-4 dark:border-slate-800/80">
          <div class="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span class="font-semibold text-slate-700 dark:text-slate-200">
              累计 API 用量 ({{ usage.requestCount }} 次调用)
            </span>
            <span class="font-mono text-slate-600 dark:text-slate-300">
              {{ usage.totalTokens.toLocaleString() }} tokens · {{ formatCostUsd(usage.estimatedCostUsd) }}
            </span>
          </div>
          <div v-if="usage.byOperation?.length" class="grid gap-2 sm:grid-cols-2">
            <div
              v-for="op in usage.byOperation"
              :key="op.operation"
              class="flex items-center justify-between rounded-lg border border-slate-200/70 px-3 py-2 text-xs dark:border-slate-800"
            >
              <span class="font-mono font-medium">{{ op.operation }}</span>
              <span class="font-mono text-slate-500">
                {{ op.count }}次 · {{ op.totalTokens }} tok · {{ formatCostUsd(op.estimatedCostUsd) }}
              </span>
            </div>
          </div>
        </div>

        <!-- Evaluation Snapshot -->
        <div
          v-if="evaluation"
          class="mt-4 rounded-xl border border-emerald-200/80 bg-emerald-50/50 p-3.5 text-xs dark:border-emerald-900/60 dark:bg-emerald-950/20"
        >
          <div class="flex items-center justify-between font-semibold text-emerald-800 dark:text-emerald-300">
            <span>RAG 评测结果 ({{ evaluation.passedCases }}/{{ evaluation.totalCases }} 通过)</span>
            <span class="font-mono">RBAC 泄露: {{ evaluation.rbacLeakCount }} · 跨租户泄露: {{ evaluation.crossTenantLeakCount }}</span>
          </div>
          <div class="mt-2 grid grid-cols-3 gap-2 font-mono text-[11px]">
            <div>准确率: {{ (evaluation.groundedAccuracy * 100).toFixed(1) }}%</div>
            <div>引用准确: {{ (evaluation.citationAccuracy * 100).toFixed(1) }}%</div>
            <div>防幻觉拒答: {{ (evaluation.unanswerableRefusalRate * 100).toFixed(1) }}%</div>
          </div>
        </div>
      </div>

      <!-- Theme Preference -->
      <div class="card p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">界面外观偏好</h3>
        <p class="mt-1 text-xs text-slate-500">主题偏好自动保存在本地浏览器存储中。</p>

        <div class="mt-4 grid grid-cols-2 gap-3">
          <button
            type="button"
            class="flex flex-col items-center gap-2 rounded-xl border p-4 text-xs font-medium transition-all"
            :class="
              theme.mode === 'light'
                ? 'border-indigo-500 bg-indigo-50/50 text-indigo-700 ring-2 ring-indigo-500/20 dark:bg-indigo-500/15 dark:text-indigo-300'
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
            class="flex flex-col items-center gap-2 rounded-xl border p-4 text-xs font-medium transition-all"
            :class="
              theme.mode === 'dark'
                ? 'border-indigo-500 bg-indigo-50/50 text-indigo-700 ring-2 ring-indigo-500/20 dark:bg-indigo-500/15 dark:text-indigo-300'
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

    <!-- Add User Modal -->
    <div
      v-if="showAddModal"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4 backdrop-blur-xs"
      @click.self="showAddModal = false"
    >
      <div class="card w-full max-w-md p-5">
        <div class="flex items-center justify-between">
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">添加工作区成员</h3>
          <button type="button" class="btn-ghost !p-1" @click="showAddModal = false">
            <X class="h-4 w-4" />
          </button>
        </div>

        <form class="mt-4 space-y-3" @submit.prevent="handleCreateUser">
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">姓名</label>
            <input v-model="newUser.fullName" type="text" required class="input-field" placeholder="李华" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">工作邮箱</label>
            <input v-model="newUser.email" type="email" required class="input-field" placeholder="lihua@company.com" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">初始密码（至少 8 位）</label>
            <input v-model="newUser.password" type="password" required minlength="8" class="input-field" />
          </div>
          <div class="grid grid-cols-2 gap-3">
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">角色</label>
              <select v-model="newUser.role" class="input-field" data-testid="create-user-role-select">
                <option value="MEMBER">MEMBER</option>
                <option value="ADMIN">ADMIN</option>
                <option v-if="auth.isGlobalAdmin" value="GLOBAL_ADMIN">GLOBAL_ADMIN</option>
              </select>
            </div>
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">部门</label>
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
