<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  FileText,
  Layers,
  Users,
  MessageSquareText,
  Clock,
  Coins,
  Upload,
  SearchCheck,
  History,
  ArrowRight,
  RefreshCw,
  ShieldAlert,
  Building2,
  Tags,
  Globe,
  ShieldCheck
} from 'lucide-vue-next'
import { adminApi, agentApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useDocumentsStore } from '@/stores/documents'
import { useToastStore } from '@/stores/toast'
import StatusBadge from '@/components/StatusBadge.vue'
import ApprovalCard from '@/components/ApprovalCard.vue'
import type { AdminOverview, ApprovalRequest } from '@/types/api'
import {
  formatBytes,
  formatCostUsd,
  formatDateTime,
  formatLatency,
  generateIdempotencyKey
} from '@/utils/format'
import { extractCompanyName, summarizeCorpusProvenance } from '@/utils/corpusMeta'

const auth = useAuthStore()
const docsStore = useDocumentsStore()
const toast = useToastStore()

const overview = ref<AdminOverview | null>(null)
const pendingApprovals = ref<ApprovalRequest[]>([])
const loading = ref(false)
const decidingId = ref<string | null>(null)

const provenance = computed(() => summarizeCorpusProvenance(docsStore.documents))

/**
 * For GLOBAL_ADMIN: prefers real tenant workspaces from GET /api/v1/workspaces
 * (sorted by chunkCount descending), falling back to document grouping if needed.
 */
const tenantDistribution = computed(() => {
  if (auth.workspaces.length > 0) {
    return [...auth.workspaces]
      .filter((w) => (w.documentCount ?? 0) > 0 || (w.chunkCount ?? 0) > 0)
      .map((w) => ({
        id: w.id,
        name: w.name,
        documentCount: w.documentCount ?? 0,
        chunkCount: w.chunkCount ?? 0,
        userCount: w.userCount ?? w.memberCount ?? 0
      }))
      .sort((a, b) => b.chunkCount - a.chunkCount || b.documentCount - a.documentCount || a.name.localeCompare(b.name))
  }
  return provenance.value.byCompany.map((c) => ({
    id: c.workspaceId || '',
    name: c.company,
    documentCount: c.documentCount,
    chunkCount: c.chunkCount,
    userCount: 0
  }))
})

const enterpriseTenantCount = computed(() => {
  if (tenantDistribution.value.length > 0) return tenantDistribution.value.length
  return overview.value?.workspaceCount ?? provenance.value.uniqueCompanies
})

const totalChunksDisplay = computed(() => {
  const count = overview.value?.totalChunks ?? docsStore.stats.totalChunks
  return `${count.toLocaleString()} 条`
})

const kpiCards = computed(() => {
  const o = overview.value
  const dStats = docsStore.stats
  return [
    {
      label: '知识库文档',
      value: o ? `${o.readyDocuments} / ${o.totalDocuments}` : `${dStats.ready} / ${dStats.total}`,
      sub: o
        ? `处理中 ${o.processingDocuments} · 失败 ${o.failedDocuments}`
        : `处理中 ${dStats.processing} · 失败 ${dStats.failed}`,
      icon: FileText,
      tone: 'text-indigo-600 bg-indigo-50 dark:text-indigo-400 dark:bg-indigo-500/15'
    },
    {
      label: '已索引企业知识条目 (Chunks)',
      value: totalChunksDisplay.value,
      sub: auth.isGlobalAdmin
        ? `覆盖 ${enterpriseTenantCount.value} 家独立企业租户 · ${provenance.value.uniqueCategories} 个领域`
        : `覆盖 ${provenance.value.uniqueCategories} 个业务知识领域`,
      icon: Layers,
      tone: 'text-violet-600 bg-violet-50 dark:text-violet-400 dark:bg-violet-500/15'
    },
    {
      label: auth.isGlobalAdmin ? '全平台活跃成员' : '活跃工作区成员',
      value: o ? String(o.totalUsers) : '—',
      sub: `当前角色：${auth.user?.role || 'MEMBER'}`,
      icon: Users,
      tone: 'text-sky-600 bg-sky-50 dark:text-sky-400 dark:bg-sky-500/15'
    },
    {
      label: '累计检索与问答',
      value: o ? o.totalQueries.toLocaleString() : '—',
      sub: o ? `会话总数 ${o.totalConversations}` : '暂无统计数据',
      icon: MessageSquareText,
      tone: 'text-emerald-600 bg-emerald-50 dark:text-emerald-400 dark:bg-emerald-500/15'
    },
    {
      label: '平均检索耗时',
      value: o ? formatLatency(o.avgRetrievalLatencyMs) : '—',
      sub: '含 Hybrid RAG 检索耗时',
      icon: Clock,
      tone: 'text-amber-600 bg-amber-50 dark:text-amber-400 dark:bg-amber-500/15'
    },
    {
      label: 'Token 消耗与估算成本',
      value: o ? formatCostUsd(o.estimatedCostUsd) : '—',
      sub: o ? `${o.totalTokens.toLocaleString()} tokens` : '按模型费率实时估算',
      icon: Coins,
      tone: 'text-rose-600 bg-rose-50 dark:text-rose-400 dark:bg-rose-500/15'
    }
  ]
})

const recentDocuments = computed(() => docsStore.documents.slice(0, 8))

function tenantSharePct(chunkCount: number): number {
  const max = tenantDistribution.value[0]?.chunkCount || 1
  return Math.max(6, Math.round((chunkCount / max) * 100))
}

async function loadDashboard() {
  loading.value = true
  try {
    const tasks: Promise<unknown>[] = [
      docsStore.fetchDocuments(),
      adminApi
        .overview()
        .then((res) => {
          overview.value = res
        })
        .catch(() => {
          overview.value = null
        })
    ]
    if (auth.isGlobalAdmin) {
      tasks.push(auth.fetchWorkspaces())
    }
    if (auth.isAdmin) {
      tasks.push(
        agentApi
          .listApprovals('PENDING')
          .then((res) => {
            pendingApprovals.value = res
          })
          .catch(() => {
            pendingApprovals.value = []
          })
      )
    }
    await Promise.allSettled(tasks)
  } finally {
    loading.value = false
  }
}

async function handleApprovalDecision(payload: {
  approvalId: string
  runId: string
  approved: boolean
  comment: string
}) {
  decidingId.value = payload.approvalId
  try {
    await agentApi.decideApproval(
      payload.approvalId,
      { approved: payload.approved, comment: payload.comment || undefined },
      generateIdempotencyKey('dash-approval')
    )
    toast.success(
      payload.approved ? '已批准敏感操作' : '已拒绝敏感操作',
      'Agent 状态机已完成后续流转并记录审计日志'
    )
    await loadDashboard()
  } catch (err) {
    toast.error('审批提交失败', err instanceof Error ? err.message : undefined)
  } finally {
    decidingId.value = null
  }
}

onMounted(() => {
  void loadDashboard()
})
</script>

<template>
  <div class="mx-auto max-w-7xl space-y-6 p-4 sm:p-6">
    <!-- Scope Banner: Global Admin vs Isolated Single Tenant -->
    <div
      v-if="auth.isGlobalAdmin"
      class="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-violet-200/90 bg-gradient-to-r from-violet-50/90 via-white to-amber-50/70 px-4 py-3 dark:border-violet-500/30 dark:from-violet-950/35 dark:via-[#11141c] dark:to-amber-950/20"
      data-testid="dashboard-global-banner"
    >
      <div class="flex items-center gap-3">
        <div
          class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-gradient-to-br from-violet-600 to-amber-500 text-white shadow-subtle"
        >
          <Globe class="h-4.5 w-4.5" />
        </div>
        <div>
          <h2 class="text-sm font-semibold text-slate-900 dark:text-white">
            全球管理员视图 · 覆盖 {{ enterpriseTenantCount }} 家独立企业租户
          </h2>
          <p class="mt-0.5 text-xs text-slate-600 dark:text-slate-400">
            全平台跨租户只读与治理权限已激活：可按租户下钻管理文档、检索全平台知识库并审批敏感 Agent 操作。
          </p>
        </div>
      </div>
      <button type="button" class="btn-secondary text-xs" :disabled="loading" @click="loadDashboard">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新指标
      </button>
    </div>

    <div
      v-else
      class="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200/90 bg-white px-4 py-3 shadow-subtle dark:border-slate-800/90 dark:bg-[#11141c]"
      data-testid="dashboard-tenant-banner"
    >
      <div class="flex items-center gap-3">
        <div
          class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
        >
          <ShieldCheck class="h-4.5 w-4.5" />
        </div>
        <div>
          <h2 class="text-sm font-semibold text-slate-900 dark:text-white">
            {{ auth.workspace?.name || '企业工作区' }} · 单租户数据隔离空间
          </h2>
          <p class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            欢迎回来，{{ auth.user?.fullName || '企业成员' }}。当前所有文档、检索与对话均严格隔离在本企业租户与您的 RBAC 权限内。
          </p>
        </div>
      </div>
      <button type="button" class="btn-secondary text-xs" :disabled="loading" @click="loadDashboard">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新指标
      </button>
    </div>

    <!-- KPI Grid -->
    <div class="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
      <div v-for="kpi in kpiCards" :key="kpi.label" class="card p-4">
        <div class="flex items-start justify-between gap-3">
          <div>
            <p class="text-xs font-medium text-slate-500 dark:text-slate-400">{{ kpi.label }}</p>
            <p class="mt-2 font-mono text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
              {{ kpi.value }}
            </p>
            <p class="mt-1 text-xs text-slate-500 dark:text-slate-400">{{ kpi.sub }}</p>
          </div>
          <div class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg" :class="kpi.tone">
            <component :is="kpi.icon" class="h-4.5 w-4.5" />
          </div>
        </div>
      </div>
    </div>

    <!-- GLOBAL_ADMIN ONLY: Multi-Tenant Enterprise Knowledge Distribution Card -->
    <div
      v-if="auth.isGlobalAdmin && tenantDistribution.length > 0"
      class="card overflow-hidden"
      data-testid="global-tenant-distribution-card"
    >
      <div
        class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/80 px-5 py-3.5 dark:border-slate-800/80"
      >
        <div class="flex items-center gap-2">
          <Building2 class="h-4 w-4 text-violet-600 dark:text-violet-400" />
          <div>
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">各企业租户知识分布</h3>
            <p class="text-xs text-slate-500 dark:text-slate-400">
              实时聚合自 {{ enterpriseTenantCount }} 家独立企业租户工作区：共 {{ provenance.totalDocuments }} 份文档、{{ provenance.totalChunks.toLocaleString() }} 条已索引知识切片
            </p>
          </div>
        </div>
        <RouterLink to="/documents" class="btn-ghost text-xs text-indigo-600 dark:text-indigo-400">
          按租户管理文档
          <ArrowRight class="h-3.5 w-3.5" />
        </RouterLink>
      </div>

      <div class="grid gap-6 p-5 lg:grid-cols-12">
        <!-- By Tenant Workspace -->
        <div class="space-y-3 lg:col-span-7">
          <p class="text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
            独立企业租户工作区 (点击下钻该租户文档)
          </p>
          <div class="grid gap-2.5 sm:grid-cols-2">
            <RouterLink
              v-for="tenant in tenantDistribution"
              :key="tenant.id || tenant.name"
              :to="
                tenant.id
                  ? { path: '/documents', query: { workspaceId: tenant.id } }
                  : { path: '/documents', query: { q: tenant.name } }
              "
              class="group rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 transition-all hover:border-violet-400 hover:bg-violet-50/40 dark:border-slate-800 dark:bg-[#0d1017] dark:hover:border-violet-500/40 dark:hover:bg-violet-500/10"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="truncate text-xs font-semibold text-slate-900 group-hover:text-violet-700 dark:text-slate-100 dark:group-hover:text-violet-300">
                  {{ tenant.name }}
                </span>
                <span class="shrink-0 font-mono text-[11px] font-semibold text-indigo-600 dark:text-indigo-400">
                  {{ tenant.chunkCount.toLocaleString() }} 条
                </span>
              </div>
              <div class="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-slate-200/80 dark:bg-slate-800">
                <div
                  class="h-full rounded-full bg-gradient-to-r from-indigo-500 to-violet-500 transition-all"
                  :style="{ width: `${tenantSharePct(tenant.chunkCount)}%` }"
                />
              </div>
              <p class="mt-1.5 font-mono text-[10px] text-slate-500 dark:text-slate-400">
                {{ tenant.documentCount }} 份文档
                <template v-if="tenant.userCount > 0"> · {{ tenant.userCount }} 名成员</template>
              </p>
            </RouterLink>
          </div>
        </div>

        <!-- By Category -->
        <div class="space-y-3 lg:col-span-5">
          <div class="flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
            <Tags class="h-3.5 w-3.5" />
            <span>全平台业务知识领域分布</span>
          </div>
          <div class="flex flex-wrap gap-2">
            <RouterLink
              v-for="cat in provenance.byCategory"
              :key="cat.category"
              :to="{ path: '/documents', query: { category: cat.category } }"
              class="inline-flex items-center gap-2 rounded-lg border border-slate-200/90 bg-white px-2.5 py-1.5 text-xs transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:bg-[#141822] dark:hover:border-indigo-500/40"
            >
              <span class="font-medium text-slate-800 dark:text-slate-200">{{ cat.label }}</span>
              <span class="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                {{ cat.documentCount }}篇 · {{ cat.chunkCount.toLocaleString() }}条
              </span>
            </RouterLink>
          </div>
        </div>
      </div>
    </div>

    <!-- SINGLE TENANT: Own Company Category Distribution Only -->
    <div
      v-else-if="!auth.isGlobalAdmin && provenance.byCategory.length > 0"
      class="card p-5"
      data-testid="tenant-category-card"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <Tags class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
          <div>
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">本公司知识库分类分布</h3>
            <p class="text-xs text-slate-500 dark:text-slate-400">
              {{ auth.workspace?.name || '当前企业工作区' }}共 {{ provenance.totalDocuments }} 份授权文档、{{ provenance.totalChunks.toLocaleString() }} 条已索引切片
            </p>
          </div>
        </div>
        <RouterLink to="/documents" class="btn-ghost text-xs text-indigo-600 dark:text-indigo-400">
          浏览全部文档
          <ArrowRight class="h-3.5 w-3.5" />
        </RouterLink>
      </div>
      <div class="mt-3.5 flex flex-wrap gap-2">
        <RouterLink
          v-for="cat in provenance.byCategory"
          :key="cat.category"
          :to="{ path: '/documents', query: { category: cat.category } }"
          class="inline-flex items-center gap-2 rounded-lg border border-slate-200/90 bg-slate-50/70 px-3 py-1.5 text-xs transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:bg-[#141822] dark:hover:border-indigo-500/40"
        >
          <span class="font-medium text-slate-800 dark:text-slate-200">{{ cat.label }}</span>
          <span class="rounded bg-white px-1.5 py-0.5 font-mono text-[10px] text-slate-600 dark:bg-slate-800 dark:text-slate-300">
            {{ cat.documentCount }}篇 · {{ cat.chunkCount.toLocaleString() }}条
          </span>
        </RouterLink>
      </div>
    </div>

    <!-- Main 2-Column Content -->
    <div class="grid gap-6 lg:grid-cols-3">
      <!-- Recent Document Processing Queue -->
      <div class="card flex flex-col lg:col-span-2">
        <div
          class="flex items-center justify-between border-b border-slate-200/80 px-5 py-3.5 dark:border-slate-800/80"
        >
          <div>
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">最近文档索引队列</h3>
            <p class="text-xs text-slate-500 dark:text-slate-400">
              文档状态自动轮询更新，支持 PDF / DOCX / Markdown / TXT
            </p>
          </div>
          <RouterLink to="/documents" class="btn-ghost text-xs text-indigo-600 dark:text-indigo-400">
            管理全部文档 ({{ docsStore.documents.length }})
            <ArrowRight class="h-3.5 w-3.5" />
          </RouterLink>
        </div>

        <div class="divide-y divide-slate-100 dark:divide-slate-800/80">
          <div
            v-if="recentDocuments.length === 0"
            class="flex flex-col items-center justify-center px-6 py-12 text-center"
          >
            <FileText class="h-8 w-8 text-slate-300 dark:text-slate-600" />
            <p class="mt-2 text-sm font-medium text-slate-700 dark:text-slate-300">暂无已上传文档</p>
            <RouterLink to="/documents" class="btn-primary mt-3 text-xs">
              <Upload class="h-3.5 w-3.5" />
              上传第一份企业制度文档
            </RouterLink>
          </div>

          <div
            v-for="doc in recentDocuments"
            :key="doc.id"
            class="flex flex-wrap items-center justify-between gap-3 px-5 py-3 hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
          >
            <div class="min-w-0 flex-1">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  v-if="auth.isGlobalAdmin"
                  class="rounded bg-violet-50 px-1.5 py-0.5 text-[10px] font-semibold text-violet-700 dark:bg-violet-500/15 dark:text-violet-300"
                >
                  {{ doc.workspaceName || extractCompanyName(doc) }}
                </span>
                <p class="truncate text-sm font-medium text-slate-900 dark:text-slate-100">
                  {{ doc.title || doc.fileName }}
                </p>
                <StatusBadge kind="access" :value="doc.accessLevel" />
              </div>
              <p class="mt-0.5 flex flex-wrap items-center gap-2 font-mono text-[11px] text-slate-500 dark:text-slate-400">
                <span>{{ doc.fileName }}</span>
                <span>·</span>
                <span>{{ formatBytes(doc.fileSizeBytes) }}</span>
                <span>·</span>
                <span>{{ doc.chunkCount.toLocaleString() }} chunks</span>
                <span>·</span>
                <span>{{ formatDateTime(doc.createdAt) }}</span>
              </p>
            </div>
            <StatusBadge kind="document" :value="doc.status" />
          </div>
        </div>
      </div>

      <!-- Right Column: Pending Approvals (ADMIN) + Quick Links -->
      <div class="space-y-6">
        <!-- Pending Approvals Card -->
        <div v-if="auth.isAdmin" class="card p-4">
          <div class="mb-3 flex items-center justify-between">
            <div class="flex items-center gap-2">
              <ShieldAlert class="h-4 w-4 text-amber-500" />
              <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
                待人工审批 ({{ pendingApprovals.length }})
              </h3>
            </div>
            <RouterLink to="/history?tab=runs" class="text-xs text-indigo-600 hover:underline dark:text-indigo-400">
              查看全部
            </RouterLink>
          </div>

          <div
            v-if="pendingApprovals.length === 0"
            class="rounded-lg border border-dashed border-slate-200 p-4 text-center text-xs text-slate-500 dark:border-slate-800 dark:text-slate-400"
          >
            当前没有待审批的敏感 Agent 操作
          </div>

          <div v-else class="space-y-3">
            <ApprovalCard
              v-for="req in pendingApprovals.slice(0, 2)"
              :key="req.id"
              :approval="req"
              :can-approve="auth.isAdmin"
              :busy="decidingId === req.id"
              @decide="handleApprovalDecision"
            />
          </div>
        </div>

        <!-- Quick Links -->
        <div class="card p-4">
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">快捷入口</h3>
          <div class="mt-3 space-y-2">
            <RouterLink
              to="/chat"
              class="flex items-center justify-between rounded-lg border border-slate-200/80 p-3 transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:hover:border-indigo-500/40 dark:hover:bg-indigo-500/10"
            >
              <div class="flex items-center gap-2.5">
                <MessageSquareText class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
                <div>
                  <p class="text-xs font-semibold text-slate-900 dark:text-slate-100">AI 知识问答</p>
                  <p class="text-[11px] text-slate-500">SSE 流式回答 + 原文引用</p>
                </div>
              </div>
              <ArrowRight class="h-4 w-4 text-slate-400" />
            </RouterLink>

            <RouterLink
              to="/documents"
              class="flex items-center justify-between rounded-lg border border-slate-200/80 p-3 transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:hover:border-indigo-500/40 dark:hover:bg-indigo-500/10"
            >
              <div class="flex items-center gap-2.5">
                <Upload class="h-4 w-4 text-violet-600 dark:text-violet-400" />
                <div>
                  <p class="text-xs font-semibold text-slate-900 dark:text-slate-100">上传企业文档</p>
                  <p class="text-[11px] text-slate-500">配置分类与密级权限</p>
                </div>
              </div>
              <ArrowRight class="h-4 w-4 text-slate-400" />
            </RouterLink>

            <RouterLink
              to="/knowledge"
              class="flex items-center justify-between rounded-lg border border-slate-200/80 p-3 transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:hover:border-indigo-500/40 dark:hover:bg-indigo-500/10"
            >
              <div class="flex items-center gap-2.5">
                <SearchCheck class="h-4 w-4 text-emerald-600 dark:text-emerald-400" />
                <div>
                  <p class="text-xs font-semibold text-slate-900 dark:text-slate-100">混合检索测试</p>
                  <p class="text-[11px] text-slate-500">对比 Vector / Keyword / Hybrid</p>
                </div>
              </div>
              <ArrowRight class="h-4 w-4 text-slate-400" />
            </RouterLink>

            <RouterLink
              to="/history"
              class="flex items-center justify-between rounded-lg border border-slate-200/80 p-3 transition-colors hover:border-indigo-300 hover:bg-indigo-50/40 dark:border-slate-800 dark:hover:border-indigo-500/40 dark:hover:bg-indigo-500/10"
            >
              <div class="flex items-center gap-2.5">
                <History class="h-4 w-4 text-amber-600 dark:text-amber-400" />
                <div>
                  <p class="text-xs font-semibold text-slate-900 dark:text-slate-100">检索与 Agent 审计日志</p>
                  <p class="text-[11px] text-slate-500">追溯每一次工具调用与审批</p>
                </div>
              </div>
              <ArrowRight class="h-4 w-4 text-slate-400" />
            </RouterLink>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
