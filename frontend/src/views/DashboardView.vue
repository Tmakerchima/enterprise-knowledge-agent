<script setup lang="ts">
// 引入 Vue 的计算属性、挂载钩子和响应式变量
import { computed, onMounted, ref } from 'vue'
// 引入总览页面需要的简洁线性图标
import {
  FileText,
  Layers,
  MessageSquareText,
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
  ShieldCheck,
  ChevronDown,
  ChevronUp
} from 'lucide-vue-next'
// 引入总览指标与人工审批后端接口
import { adminApi, agentApi } from '@/api/endpoints'
// 引入登录用户与租户仓库
import { useAuthStore } from '@/stores/auth'
// 引入企业文档仓库
import { useDocumentsStore } from '@/stores/documents'
// 引入轻提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入统一状态徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入人工审批交互卡片组件
import ApprovalCard from '@/components/ApprovalCard.vue'
// 引入总览数据与审批请求类型
import type { AdminOverview, ApprovalRequest } from '@/types/api'
// 引入大小、花费、时间、耗时格式化和幂等键工具
import {
  formatBytes,
  formatCostUsd,
  formatDateTime,
  formatLatency,
  generateIdempotencyKey
} from '@/utils/format'
// 引入企业来源提取和统计汇总工具
import { extractCompanyName, summarizeCorpusProvenance } from '@/utils/corpusMeta'

// 拿到当前账号身份和全部租户列表仓库
const auth = useAuthStore()
// 拿到当前文档列表仓库
const docsStore = useDocumentsStore()
// 拿到提示气泡仓库
const toast = useToastStore()

// 后端返回的知识库总览统计数字
const overview = ref<AdminOverview | null>(null)
// 待管理员处理的敏感操作审批队列
const pendingApprovals = ref<ApprovalRequest[]>([])
// 页面刷新中状态
const loading = ref(false)
// 正在提交审批结果的单据 ID
const decidingId = ref<string | null>(null)
// 渐进式披露：全球管理员的企业分布默认只展示前 5 家，点按钮再展开全部
const showAllTenants = ref(false)
// 渐进式披露：业务分类标签默认折叠，点按钮才展开，减少满屏彩色小标签干扰
const showCategories = ref(false)

// 按已加载文档动态计算来源与分类统计
const provenance = computed(() => summarizeCorpusProvenance(docsStore.documents))

// 为全球管理员整理各企业租户分布（优先用后端 /workspaces 真实统计）
const tenantDistribution = computed(() => {
  // 如果后端返回了全平台租户列表，就按知识切片数从多到少排序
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
  // 兜底从文档列表聚合
  return provenance.value.byCompany.map((c) => ({
    id: c.workspaceId || '',
    name: c.company,
    documentCount: c.documentCount,
    chunkCount: c.chunkCount,
    userCount: 0
  }))
})

// 默认只露前 5 家企业，点击“展开全部”后再完整呈现
const visibleTenants = computed(() =>
  showAllTenants.value ? tenantDistribution.value : tenantDistribution.value.slice(0, 5)
)

// 计算有文档的企业租户总数
const enterpriseTenantCount = computed(() => {
  if (tenantDistribution.value.length > 0) return tenantDistribution.value.length
  return overview.value?.workspaceCount ?? provenance.value.uniqueCompanies
})

// 把知识条目总数格式化成带千分位逗号的清晰大数字（例如 2,551 条）
const totalChunksDisplay = computed(() => {
  const count = overview.value?.totalChunks ?? docsStore.stats.totalChunks
  return `${count.toLocaleString()} 条`
})

// 安静精简的 4 张核心 KPI 指标卡：一排四格，一眼扫清核心数字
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
      icon: FileText
    },
    {
      label: '已索引企业知识条目 (Chunks)',
      value: totalChunksDisplay.value,
      sub: auth.isGlobalAdmin
        ? `覆盖 ${enterpriseTenantCount.value} 家独立企业租户`
        : `覆盖 ${provenance.value.uniqueCategories} 个业务分类`,
      icon: Layers
    },
    {
      label: '累计问答与平均耗时',
      value: o ? o.totalQueries.toLocaleString() : '—',
      sub: o ? `平均检索 ${formatLatency(o.avgRetrievalLatencyMs)} · ${o.totalUsers} 名成员` : '实时统计中',
      icon: MessageSquareText
    },
    {
      label: 'Token 消耗与估算成本',
      value: o ? formatCostUsd(o.estimatedCostUsd) : '—',
      sub: o ? `${o.totalTokens.toLocaleString()} tokens` : '按模型费率实时估算',
      icon: Coins
    }
  ]
})

// 最近索引队列只展示最新 6 份，清爽不冗长
const recentDocuments = computed(() => docsStore.documents.slice(0, 6))

// 计算每家企业进度条相对最长那家的百分比宽度
function tenantSharePct(chunkCount: number): number {
  const max = tenantDistribution.value[0]?.chunkCount || 1
  return Math.max(8, Math.round((chunkCount / max) * 100))
}

// 并发拉取文档列表、总览指标、租户列表和待审批单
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
    // 全球管理员加载全部企业租户统计
    if (auth.isGlobalAdmin) {
      tasks.push(auth.fetchWorkspaces())
    }
    // 管理员加载待审批敏感操作队列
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
    // 等所有请求各自落定，互不拖累
    await Promise.allSettled(tasks)
  } finally {
    loading.value = false
  }
}

// 在总览页直接处理待审批的敏感操作
async function handleApprovalDecision(payload: {
  approvalId: string
  runId: string
  approved: boolean
  comment: string
}) {
  decidingId.value = payload.approvalId
  try {
    // 带着幂等键提交审批决定，避免网络抖动重复执行
    await agentApi.decideApproval(
      payload.approvalId,
      { approved: payload.approved, comment: payload.comment || undefined },
      generateIdempotencyKey('dash-approval')
    )
    toast.success(
      payload.approved ? '已批准敏感操作' : '已拒绝敏感操作',
      'Agent 状态机已完成后续流转'
    )
    // 重新刷新指标和审批数量
    await loadDashboard()
  } catch (err) {
    toast.error('审批提交失败', err instanceof Error ? err.message : undefined)
  } finally {
    decidingId.value = null
  }
}

// 进入总览页时自动加载最新数据
onMounted(() => {
  void loadDashboard()
})
</script>

<template>
  <!-- 宽裕留白的单列节奏总览页 -->
  <div class="mx-auto max-w-6xl space-y-7 p-5 sm:p-8">
    <!-- 顶部安静身份横条：区分全球管理员与独立单租户视角 -->
    <div
      v-if="auth.isGlobalAdmin"
      class="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200/80 bg-white px-5 py-4 dark:border-slate-800/80 dark:bg-[#131722]"
      data-testid="dashboard-global-banner"
    >
      <div class="flex items-center gap-3">
        <!-- 简洁紫色全球图标 -->
        <div
          class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-violet-50 text-violet-600 dark:bg-violet-500/15 dark:text-violet-300"
        >
          <Globe class="h-4.5 w-4.5" />
        </div>
        <div>
          <h2 class="text-sm font-semibold text-slate-900 dark:text-white">
            全球管理员视图 · 覆盖 {{ enterpriseTenantCount }} 家独立企业租户
          </h2>
          <p class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            可跨租户检索、按企业下钻文档并处理敏感操作审批。
          </p>
        </div>
      </div>
      <!-- 安静刷新按钮 -->
      <button type="button" class="btn-secondary text-xs" :disabled="loading" @click="loadDashboard">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新
      </button>
    </div>
    <div
      v-else
      class="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200/80 bg-white px-5 py-4 dark:border-slate-800/80 dark:bg-[#131722]"
      data-testid="dashboard-tenant-banner"
    >
      <div class="flex items-center gap-3">
        <!-- 简洁靛蓝盾牌图标 -->
        <div
          class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
        >
          <ShieldCheck class="h-4.5 w-4.5" />
        </div>
        <div>
          <h2 class="text-sm font-semibold text-slate-900 dark:text-white">
            {{ auth.workspace?.name || '企业工作区' }} · 单租户数据隔离空间
          </h2>
          <p class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            欢迎回来，{{ auth.user?.fullName || '企业成员' }}，所有文档与问答均严格隔离在本企业内部。
          </p>
        </div>
      </div>
      <!-- 安静刷新按钮 -->
      <button type="button" class="btn-secondary text-xs" :disabled="loading" @click="loadDashboard">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新
      </button>
    </div>

    <!-- 仅在确实有待审批单时才醒目弹出审批提醒区，平时零噪音 -->
    <div
      v-if="auth.isAdmin && pendingApprovals.length > 0"
      class="card border-amber-200/80 p-5 dark:border-amber-800/60"
    >
      <div class="mb-3 flex items-center justify-between">
        <div class="flex items-center gap-2">
          <ShieldAlert class="h-4 w-4 text-amber-500" />
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
            待处理人工审批 ({{ pendingApprovals.length }})
          </h3>
        </div>
        <RouterLink to="/history?tab=runs" class="text-xs text-indigo-600 hover:underline dark:text-indigo-400">
          查看全部
        </RouterLink>
      </div>
      <div class="grid gap-3 lg:grid-cols-2">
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

    <!-- 精简 4 格核心 KPI 大数字行（单一冷静色调，无彩虹干扰） -->
    <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
      <div v-for="kpi in kpiCards" :key="kpi.label" class="card p-5">
        <div class="flex items-center justify-between gap-2">
          <p class="text-xs font-medium text-slate-500 dark:text-slate-400">{{ kpi.label }}</p>
          <component :is="kpi.icon" class="h-4 w-4 text-slate-400 dark:text-slate-500" />
        </div>
        <p class="mt-3 font-mono text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
          {{ kpi.value }}
        </p>
        <p class="mt-1.5 text-xs text-slate-500 dark:text-slate-400">{{ kpi.sub }}</p>
      </div>
    </div>

    <!-- 全球管理员企业分布（默认仅展示前 5 家 + 一键展开全部）；单租户仅展示本公司分类 -->
    <div
      v-if="auth.isGlobalAdmin && tenantDistribution.length > 0"
      class="card overflow-hidden"
      data-testid="global-tenant-distribution-card"
    >
      <div
        class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/70 px-5 py-4 dark:border-slate-800/80"
      >
        <div class="flex items-center gap-2">
          <Building2 class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
            各企业租户知识分布（共 {{ enterpriseTenantCount }} 家）
          </h3>
        </div>
        <div class="flex items-center gap-2">
          <!-- 渐进式披露开关：按需展开业务分类标签 -->
          <button
            v-if="provenance.byCategory.length > 0"
            type="button"
            class="btn-ghost !py-1 text-xs"
            @click="showCategories = !showCategories"
          >
            <Tags class="h-3.5 w-3.5" />
            {{ showCategories ? '收起分类' : `查看 ${provenance.byCategory.length} 个分类` }}
          </button>
          <RouterLink to="/documents" class="btn-ghost !py-1 text-xs text-indigo-600 dark:text-indigo-400">
            文档库
            <ArrowRight class="h-3.5 w-3.5" />
          </RouterLink>
        </div>
      </div>

      <div class="space-y-3 p-5">
        <!-- 清爽单列进度条清单：默认最多 5 家，视觉极易扫视 -->
        <div class="space-y-2.5">
          <RouterLink
            v-for="tenant in visibleTenants"
            :key="tenant.id || tenant.name"
            :to="
              tenant.id
                ? { path: '/documents', query: { workspaceId: tenant.id } }
                : { path: '/documents', query: { q: tenant.name } }
            "
            class="group flex items-center gap-4 rounded-xl px-3 py-2.5 transition-colors hover:bg-slate-50 dark:hover:bg-slate-800/40"
          >
            <!-- 企业名称 -->
            <span class="w-40 shrink-0 truncate text-xs font-semibold text-slate-800 group-hover:text-indigo-600 dark:text-slate-100 dark:group-hover:text-indigo-300">
              {{ tenant.name }}
            </span>
            <!-- 极简浅靛蓝比例条 -->
            <div class="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-100 dark:bg-slate-800">
              <div
                class="h-full rounded-full bg-indigo-500/80 transition-all dark:bg-indigo-400/80"
                :style="{ width: `${tenantSharePct(tenant.chunkCount)}%` }"
              />
            </div>
            <!-- 文档数和切片数 -->
            <span class="shrink-0 font-mono text-xs text-slate-500 dark:text-slate-400">
              {{ tenant.documentCount }} 篇 ·
              <strong class="text-slate-800 dark:text-slate-200">{{ tenant.chunkCount.toLocaleString() }}</strong> 条
            </span>
          </RouterLink>
        </div>

        <!-- 超过 5 家企业时显示安静的“展开全部 / 收起”按钮 -->
        <div v-if="tenantDistribution.length > 5" class="pt-1">
          <button
            type="button"
            class="btn-ghost text-xs text-indigo-600 dark:text-indigo-400"
            data-testid="toggle-all-tenants"
            @click="showAllTenants = !showAllTenants"
          >
            <ChevronUp v-if="showAllTenants" class="h-3.5 w-3.5" />
            <ChevronDown v-else class="h-3.5 w-3.5" />
            {{ showAllTenants ? '收起至前 5 家企业' : `展开全部 ${tenantDistribution.length} 家企业` }}
          </button>
        </div>

        <!-- 用户主动点开时才显示业务分类标签 -->
        <div
          v-if="showCategories"
          class="flex flex-wrap gap-2 border-t border-slate-200/70 pt-4 dark:border-slate-800/80"
        >
          <RouterLink
            v-for="cat in provenance.byCategory"
            :key="cat.category"
            :to="{ path: '/documents', query: { category: cat.category } }"
            class="inline-flex items-center gap-1.5 rounded-lg border border-slate-200/80 bg-[#fafbfc] px-2.5 py-1 text-xs text-slate-700 hover:border-indigo-300 dark:border-slate-800 dark:bg-[#0d1017] dark:text-slate-300"
          >
            <span>{{ cat.label }}</span>
            <span class="font-mono text-[10px] text-slate-400">{{ cat.documentCount }}</span>
          </RouterLink>
        </div>
      </div>
    </div>
    <div
      v-else-if="!auth.isGlobalAdmin && provenance.byCategory.length > 0"
      class="card p-5"
      data-testid="tenant-category-card"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <Tags class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
            本公司知识分类（{{ provenance.totalDocuments }} 份文档 · {{ provenance.totalChunks.toLocaleString() }} 条切片）
          </h3>
        </div>
        <RouterLink to="/documents" class="btn-ghost !py-1 text-xs text-indigo-600 dark:text-indigo-400">
          查看全部
          <ArrowRight class="h-3.5 w-3.5" />
        </RouterLink>
      </div>
      <div class="mt-3.5 flex flex-wrap gap-2">
        <RouterLink
          v-for="cat in provenance.byCategory"
          :key="cat.category"
          :to="{ path: '/documents', query: { category: cat.category } }"
          class="inline-flex items-center gap-2 rounded-xl border border-slate-200/80 bg-[#fafbfc] px-3 py-1.5 text-xs text-slate-700 transition-colors hover:border-indigo-300 dark:border-slate-800 dark:bg-[#0d1017] dark:text-slate-200"
        >
          <span class="font-medium">{{ cat.label }}</span>
          <span class="font-mono text-[11px] text-slate-400">
            {{ cat.documentCount }} 篇 · {{ cat.chunkCount.toLocaleString() }} 条
          </span>
        </RouterLink>
      </div>
    </div>

    <!-- 下方两栏：最近文档列表 + 极简快捷入口 -->
    <div class="grid gap-6 lg:grid-cols-3">
      <!-- 最近文档队列 -->
      <div class="card flex flex-col lg:col-span-2">
        <div
          class="flex items-center justify-between border-b border-slate-200/70 px-5 py-4 dark:border-slate-800/80"
        >
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">最近文档</h3>
          <RouterLink to="/documents" class="btn-ghost !py-1 text-xs text-indigo-600 dark:text-indigo-400">
            全部 {{ docsStore.documents.length }} 份
            <ArrowRight class="h-3.5 w-3.5" />
          </RouterLink>
        </div>

        <div class="divide-y divide-slate-100 dark:divide-slate-800/70">
          <!-- 空列表引导上传 -->
          <div
            v-if="recentDocuments.length === 0"
            class="flex flex-col items-center justify-center px-6 py-12 text-center"
          >
            <FileText class="h-7 w-7 text-slate-300 dark:text-slate-600" />
            <p class="mt-2 text-sm font-medium text-slate-600 dark:text-slate-300">暂无文档</p>
            <RouterLink to="/documents" class="btn-primary mt-3 text-xs">
              <Upload class="h-3.5 w-3.5" />
              上传第一份企业文档
            </RouterLink>
          </div>

          <!-- 逐条展示最新文档行，精简元数据 -->
          <div
            v-for="doc in recentDocuments"
            :key="doc.id"
            class="flex flex-wrap items-center justify-between gap-3 px-5 py-3.5 hover:bg-slate-50/70 dark:hover:bg-slate-800/25"
          >
            <div class="min-w-0 flex-1">
              <div class="flex flex-wrap items-center gap-2">
                <!-- 全球管理员显示文档归属企业 -->
                <span
                  v-if="auth.isGlobalAdmin"
                  class="rounded-md bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                >
                  {{ doc.workspaceName || extractCompanyName(doc) }}
                </span>
                <p class="truncate text-sm font-medium text-slate-800 dark:text-slate-100">
                  {{ doc.title || doc.fileName }}
                </p>
                <StatusBadge kind="access" :value="doc.accessLevel" />
              </div>
              <p class="mt-1 font-mono text-[11px] text-slate-400">
                {{ doc.chunkCount.toLocaleString() }} chunks · {{ formatBytes(doc.fileSizeBytes) }} · {{ formatDateTime(doc.createdAt) }}
              </p>
            </div>
            <StatusBadge kind="document" :value="doc.status" />
          </div>
        </div>
      </div>

      <!-- 右侧安静快捷入口列表 -->
      <div class="card h-fit p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">快捷入口</h3>
        <div class="mt-3.5 space-y-2">
          <!-- 进入 AI 知识问答 -->
          <RouterLink
            to="/chat"
            class="flex items-center justify-between rounded-xl border border-slate-200/75 px-3.5 py-3 text-xs font-medium text-slate-700 transition-colors hover:border-indigo-300 hover:bg-indigo-50/30 dark:border-slate-800 dark:text-slate-200 dark:hover:border-indigo-500/40"
          >
            <span class="flex items-center gap-2.5">
              <MessageSquareText class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
              AI 知识对话
            </span>
            <ArrowRight class="h-3.5 w-3.5 text-slate-400" />
          </RouterLink>
          <!-- 进入文档上传管理 -->
          <RouterLink
            to="/documents"
            class="flex items-center justify-between rounded-xl border border-slate-200/75 px-3.5 py-3 text-xs font-medium text-slate-700 transition-colors hover:border-indigo-300 hover:bg-indigo-50/30 dark:border-slate-800 dark:text-slate-200 dark:hover:border-indigo-500/40"
          >
            <span class="flex items-center gap-2.5">
              <Upload class="h-4 w-4 text-slate-500" />
              上传与管理文档
            </span>
            <ArrowRight class="h-3.5 w-3.5 text-slate-400" />
          </RouterLink>
          <!-- 进入混合检索测试 -->
          <RouterLink
            to="/knowledge"
            class="flex items-center justify-between rounded-xl border border-slate-200/75 px-3.5 py-3 text-xs font-medium text-slate-700 transition-colors hover:border-indigo-300 hover:bg-indigo-50/30 dark:border-slate-800 dark:text-slate-200 dark:hover:border-indigo-500/40"
          >
            <span class="flex items-center gap-2.5">
              <SearchCheck class="h-4 w-4 text-slate-500" />
              混合检索实验室
            </span>
            <ArrowRight class="h-3.5 w-3.5 text-slate-400" />
          </RouterLink>
          <!-- 进入历史审计与审批队列 -->
          <RouterLink
            to="/history?tab=runs"
            class="flex items-center justify-between rounded-xl border border-slate-200/75 px-3.5 py-3 text-xs font-medium text-slate-700 transition-colors hover:border-indigo-300 hover:bg-indigo-50/30 dark:border-slate-800 dark:text-slate-200 dark:hover:border-indigo-500/40"
          >
            <span class="flex items-center gap-2.5">
              <History class="h-4 w-4 text-slate-500" />
              审批与审计日志
            </span>
            <ArrowRight class="h-3.5 w-3.5 text-slate-400" />
          </RouterLink>
        </div>
      </div>
    </div>
  </div>
</template>
