<script setup lang="ts">
// 引入 Vue 的挂载钩子、响应式变量和监听器
import { onMounted, ref, watch } from 'vue'
// 引入路由读取和切换参数工具
import { useRoute, useRouter } from 'vue-router'
// 引入对话、检索、轨迹、外链、删除、刷新、加载、播放、停止、查看和关闭图标
import {
  MessageSquare,
  SearchCheck,
  GitBranch,
  ExternalLink,
  Trash2,
  RefreshCw,
  Loader2,
  Play,
  Square,
  Eye,
  X
} from 'lucide-vue-next'
// 引入检索日志、Agent 运行记录、审批和对话历史接口
import { adminApi, agentApi, conversationsApi } from '@/api/endpoints'
// 引入用户权限仓库
import { useAuthStore } from '@/stores/auth'
// 引入轻提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入统一状态徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入人工审批交互卡片组件
import ApprovalCard from '@/components/ApprovalCard.vue'
// 引入运行详情、审批、对话和检索日志类型
import type {
  AgentRunDetail,
  AgentRunSummary,
  ApprovalRequest,
  Conversation,
  RetrievalLogItem
} from '@/types/api'
// 引入费用、时间、耗时、评分格式化和幂等键工具
import {
  formatCostUsd,
  formatDateTime,
  formatLatency,
  formatScore,
  generateIdempotencyKey
} from '@/utils/format'

// 读取网址 ?tab= 参数，方便直达指定日志页签
const route = useRoute()
// 拿到路由遥控器同步网址参数
const router = useRouter()
// 拿到用户角色仓库
const auth = useAuthStore()
// 拿到轻提示仓库
const toast = useToastStore()

// 定义三个清晰页签类型：会话历史 / 检索日志 / Agent 与审批
type HistoryTab = 'conversations' | 'logs' | 'runs'
// 当前激活的页签，默认按网址参数决定
const activeTab = ref<HistoryTab>(
  route.query.tab === 'logs' || route.query.tab === 'runs'
    ? (route.query.tab as HistoryTab)
    : 'conversations'
)

// 当前页签的数据加载中标记
const loading = ref(false)
// 会话历史列表
const conversations = ref<Conversation[]>([])
// 知识检索审计日志列表
const retrievalLogs = ref<RetrievalLogItem[]>([])
// Agent 状态机历史运行记录
const agentRuns = ref<AgentRunSummary[]>([])
// 敏感操作的人工审批记录
const approvals = ref<ApprovalRequest[]>([])

// 弹窗里正在查看详细轨迹的那一条 Agent 运行
const selectedRunDetail = ref<AgentRunDetail | null>(null)
// 轨迹详情加载中状态
const runDetailLoading = ref(false)
// 正在提交审批决定的单据 ID
const decidingId = ref<string | null>(null)

// 切换页签时更新网址参数并只拉取当前页签需要的数据
watch(activeTab, (tab) => {
  void router.replace({ query: { tab } })
  void loadCurrentTab()
})

// 按当前页签请求对应的后端真实日志接口
async function loadCurrentTab() {
  loading.value = true
  try {
    if (activeTab.value === 'conversations') {
      conversations.value = await conversationsApi.list()
    } else if (activeTab.value === 'logs') {
      retrievalLogs.value = await adminApi.retrievalLogs()
    } else {
      // 并行拉取运行历史和审批清单，加快打开速度
      const [runsRes, approvalsRes] = await Promise.all([
        agentApi.listRuns(),
        agentApi.listApprovals()
      ])
      agentRuns.value = runsRes
      approvals.value = approvalsRes
    }
  } catch (err) {
    toast.error('加载数据失败', err instanceof Error ? err.message : undefined)
  } finally {
    loading.value = false
  }
}

// 删除一条历史对话记录
async function deleteConv(id: string) {
  try {
    await conversationsApi.remove(id)
    conversations.value = conversations.value.filter((c) => c.id !== id)
    toast.success('会话已删除')
  } catch (err) {
    toast.error('删除失败', err instanceof Error ? err.message : undefined)
  }
}

// 点开某条 Agent 运行查看完整状态跳转与工具入参出参
async function inspectRun(runId: string) {
  runDetailLoading.value = true
  try {
    selectedRunDetail.value = await agentApi.getRun(runId)
  } catch (err) {
    toast.error('读取执行轨迹失败', err instanceof Error ? err.message : undefined)
  } finally {
    runDetailLoading.value = false
  }
}

// 在详情弹窗里给运行中的 Agent 发送中断信号
async function handleInterruptRun(runId: string) {
  try {
    const updated = await agentApi.interruptRun(runId)
    selectedRunDetail.value = updated
    toast.warning('已中断任务并保存检查点')
    await loadCurrentTab()
  } catch (err) {
    toast.error('中断失败', err instanceof Error ? err.message : undefined)
  }
}

// 让已中断的 Agent 从检查点继续执行完成
async function handleResumeRun(runId: string) {
  try {
    await agentApi.resumeRun(runId, generateIdempotencyKey('hist-resume'))
    toast.success('任务已恢复完成')
    await inspectRun(runId)
    await loadCurrentTab()
  } catch (err) {
    toast.error('恢复失败', err instanceof Error ? err.message : undefined)
  }
}

// 管理员在审批卡片上做出批准或拒绝决定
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
      generateIdempotencyKey('hist-approval')
    )
    toast.success(payload.approved ? '已批准操作' : '已拒绝操作')
    await loadCurrentTab()
    if (selectedRunDetail.value?.id === payload.runId) {
      await inspectRun(payload.runId)
    }
  } catch (err) {
    toast.error('审批提交失败', err instanceof Error ? err.message : undefined)
  } finally {
    decidingId.value = null
  }
}

// 美化轨迹步骤里的 JSON 字符串方便阅读
function prettyJson(raw?: string | null): string {
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

// 进入页面自动加载当前选中的页签
onMounted(() => {
  void loadCurrentTab()
})
</script>

<template>
  <!-- 宽裕留白的历史与审计日志页，一次只专注看一个页签 -->
  <div class="mx-auto max-w-6xl space-y-6 p-5 sm:p-8">
    <!-- 顶部 3 页签切换条和安静刷新按钮 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex flex-wrap rounded-xl bg-slate-200/65 p-1 dark:bg-slate-800/80">
        <!-- 页签 1：会话历史 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-medium transition-colors"
          :class="
            activeTab === 'conversations'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'conversations'"
        >
          <MessageSquare class="h-3.5 w-3.5" />
          会话历史
        </button>
        <!-- 页签 2：检索日志 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-medium transition-colors"
          :class="
            activeTab === 'logs'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'logs'"
        >
          <SearchCheck class="h-3.5 w-3.5" />
          检索日志
        </button>
        <!-- 页签 3：Agent 与审批 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-medium transition-colors"
          :class="
            activeTab === 'runs'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'runs'"
        >
          <GitBranch class="h-3.5 w-3.5" />
          Agent 与审批
        </button>
      </div>

      <button type="button" class="btn-secondary !py-1.5 text-xs" :disabled="loading" @click="loadCurrentTab">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新
      </button>
    </div>

    <!-- 三个页签内容互斥展示 -->
    <div v-if="activeTab === 'conversations'" class="card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/70 bg-[#fafbfc] text-[11px] font-medium text-slate-500 dark:border-slate-800 dark:bg-[#151a26]"
          >
            <tr>
              <th class="px-5 py-3">对话标题</th>
              <th class="px-4 py-3">消息数</th>
              <th class="px-4 py-3">最近更新</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/70">
            <tr v-if="conversations.length === 0">
              <td colspan="4" class="px-5 py-14 text-center text-slate-400">暂无历史会话</td>
            </tr>
            <tr
              v-for="conv in conversations"
              :key="conv.id"
              class="hover:bg-slate-50/70 dark:hover:bg-slate-800/25"
            >
              <td class="px-5 py-4 font-medium text-slate-900 dark:text-slate-100">
                {{ conv.title || '未命名会话' }}
              </td>
              <td class="px-4 py-4 font-mono text-slate-500">
                {{ conv.messageCount ?? '—' }}
              </td>
              <td class="px-4 py-4 font-mono text-[11px] text-slate-400">
                {{ formatDateTime(conv.updatedAt) }}
              </td>
              <td class="px-5 py-4 text-right">
                <div class="inline-flex items-center gap-1.5">
                  <RouterLink :to="`/chat/${conv.id}`" class="btn-secondary !px-2.5 !py-1 text-xs">
                    <ExternalLink class="h-3 w-3" />
                    打开
                  </RouterLink>
                  <button
                    type="button"
                    class="btn-ghost !p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-500 dark:hover:bg-rose-950/40"
                    @click="deleteConv(conv.id)"
                  >
                    <Trash2 class="h-3.5 w-3.5" />
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <div v-else-if="activeTab === 'logs'" class="card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/70 bg-[#fafbfc] text-[11px] font-medium text-slate-500 dark:border-slate-800 dark:bg-[#151a26]"
          >
            <tr>
              <th class="px-5 py-3">检索查询</th>
              <th class="px-4 py-3">模式</th>
              <th class="px-4 py-3">最高分</th>
              <th class="px-4 py-3">命中</th>
              <th class="px-4 py-3">耗时</th>
              <th class="px-4 py-3">用户</th>
              <th class="px-5 py-3">时间</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/70">
            <tr v-if="retrievalLogs.length === 0">
              <td colspan="7" class="px-5 py-14 text-center text-slate-400">暂无检索日志</td>
            </tr>
            <tr
              v-for="log in retrievalLogs"
              :key="log.id"
              class="hover:bg-slate-50/70 dark:hover:bg-slate-800/25"
            >
              <td class="max-w-sm truncate px-5 py-4 font-medium text-slate-900 dark:text-slate-100" :title="log.query">
                {{ log.query }}
              </td>
              <td class="px-4 py-4">
                <StatusBadge kind="mode" :value="log.mode" />
              </td>
              <td class="px-4 py-4 font-mono text-slate-700 dark:text-slate-300">
                {{ formatScore(log.topScore) }}
              </td>
              <td class="px-4 py-4 font-mono text-slate-600 dark:text-slate-300">
                {{ log.resultCount }}
              </td>
              <td class="px-4 py-4 font-mono text-slate-500">
                {{ formatLatency(log.latencyMs) }}
              </td>
              <td class="px-4 py-4 font-mono text-[11px] text-slate-400">
                {{ log.userEmail || '—' }}
              </td>
              <td class="px-5 py-4 font-mono text-[11px] text-slate-400">
                {{ formatDateTime(log.createdAt) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <div v-else class="space-y-6">
      <!-- 人工审批记录区 -->
      <div class="card p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
          人工审批记录 ({{ approvals.length }})
        </h3>
        <div
          v-if="approvals.length === 0"
          class="mt-4 rounded-xl border border-dashed border-slate-200 py-8 text-center text-xs text-slate-400 dark:border-slate-800"
        >
          暂无人工审批请求
        </div>
        <div v-else class="mt-4 grid gap-3 lg:grid-cols-2">
          <ApprovalCard
            v-for="req in approvals"
            :key="req.id"
            :approval="req"
            :can-approve="auth.isAdmin"
            :busy="decidingId === req.id"
            @decide="handleApprovalDecision"
          />
        </div>
      </div>

      <!-- Agent 状态机历史运行表 -->
      <div class="card overflow-hidden">
        <div class="border-b border-slate-200/70 px-5 py-4 dark:border-slate-800/80">
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
            Agent 执行历史 ({{ agentRuns.length }})
          </h3>
        </div>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-xs">
            <thead
              class="border-b border-slate-200/70 bg-[#fafbfc] text-[11px] font-medium text-slate-500 dark:border-slate-800 dark:bg-[#151a26]"
            >
              <tr>
                <th class="px-5 py-3">用户指令</th>
                <th class="px-4 py-3">状态</th>
                <th class="px-4 py-3">依据</th>
                <th class="px-4 py-3">耗时</th>
                <th class="px-4 py-3">时间</th>
                <th class="px-5 py-3 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 dark:divide-slate-800/70">
              <tr v-if="agentRuns.length === 0">
                <td colspan="6" class="px-5 py-14 text-center text-slate-400">暂无运行记录</td>
              </tr>
              <tr
                v-for="run in agentRuns"
                :key="run.id"
                class="hover:bg-slate-50/70 dark:hover:bg-slate-800/25"
              >
                <td class="max-w-xs truncate px-5 py-4 font-medium text-slate-900 dark:text-slate-100">
                  {{ run.userMessage }}
                </td>
                <td class="px-4 py-4">
                  <StatusBadge kind="agent" :value="run.state" />
                </td>
                <td class="px-4 py-4">
                  <span v-if="run.grounded === true" class="text-emerald-600 dark:text-emerald-400">
                    Grounded
                  </span>
                  <span v-else-if="run.grounded === false" class="text-amber-600 dark:text-amber-400">
                    Ungrounded
                  </span>
                  <span v-else class="text-slate-400">—</span>
                </td>
                <td class="px-4 py-4 font-mono text-slate-500">
                  {{ formatLatency(run.latencyMs) }}
                </td>
                <td class="px-4 py-4 font-mono text-[11px] text-slate-400">
                  {{ formatDateTime(run.createdAt) }}
                </td>
                <td class="px-5 py-4 text-right">
                  <div class="inline-flex items-center gap-1">
                    <button
                      type="button"
                      class="btn-secondary !px-2.5 !py-1 text-xs"
                      @click="inspectRun(run.id)"
                    >
                      <Eye class="h-3.5 w-3.5" />
                      Trace
                    </button>
                    <button
                      v-if="run.state === 'INTERRUPTED'"
                      type="button"
                      class="btn-primary !px-2.5 !py-1 text-xs"
                      @click="handleResumeRun(run.id)"
                    >
                      <Play class="h-3 w-3" />
                      恢复
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- 单次 Agent 执行轨迹弹窗 -->
    <div
      v-if="selectedRunDetail || runDetailLoading"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/45 p-4 backdrop-blur-xs"
      @click.self="selectedRunDetail = null"
    >
      <div class="card flex max-h-[85vh] w-full max-w-3xl flex-col overflow-hidden">
        <div
          class="flex items-center justify-between border-b border-slate-200/80 px-5 py-4 dark:border-slate-800"
        >
          <div class="flex items-center gap-2">
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">Agent 执行轨迹</h3>
            <StatusBadge v-if="selectedRunDetail" kind="agent" :value="selectedRunDetail.state" />
          </div>
          <button type="button" class="btn-ghost !p-1" @click="selectedRunDetail = null">
            <X class="h-4 w-4" />
          </button>
        </div>

        <!-- 加载中或详情内容二选一 -->
        <div v-if="runDetailLoading" class="flex items-center justify-center py-14 text-xs text-slate-400">
          <Loader2 class="mr-2 h-4 w-4 animate-spin" />
          加载轨迹中…
        </div>
        <div v-else-if="selectedRunDetail" class="flex-1 space-y-4 overflow-y-auto p-5 text-xs">
          <!-- 耗时与成本概览 -->
          <div class="grid gap-3 rounded-2xl bg-[#fafbfc] p-4 dark:bg-[#0d1017] sm:grid-cols-4">
            <div>
              <p class="text-[10px] text-slate-400">Run ID</p>
              <p class="mt-0.5 font-mono font-semibold">{{ selectedRunDetail.id.slice(0, 12) }}</p>
            </div>
            <div>
              <p class="text-[10px] text-slate-400">耗时</p>
              <p class="mt-0.5 font-mono font-semibold">{{ formatLatency(selectedRunDetail.latencyMs) }}</p>
            </div>
            <div>
              <p class="text-[10px] text-slate-400">Token 用量</p>
              <p class="mt-0.5 font-mono font-semibold">
                {{ selectedRunDetail.usage?.totalTokens ?? '—' }}
              </p>
            </div>
            <div>
              <p class="text-[10px] text-slate-400">估算成本</p>
              <p class="mt-0.5 font-mono font-semibold">
                {{ formatCostUsd(selectedRunDetail.usage?.estimatedCostUsd) }}
              </p>
            </div>
          </div>

          <!-- 支持中途中断或断点恢复 -->
          <div class="flex flex-wrap gap-2">
            <button
              v-if="['PLANNING', 'RETRIEVING', 'TOOL_EXECUTING', 'SYNTHESIZING'].includes(selectedRunDetail.state)"
              type="button"
              class="btn-danger text-xs"
              @click="handleInterruptRun(selectedRunDetail.id)"
            >
              <Square class="h-3 w-3 fill-current" />
              协作中断
            </button>
            <button
              v-if="selectedRunDetail.state === 'INTERRUPTED'"
              type="button"
              class="btn-primary text-xs"
              @click="handleResumeRun(selectedRunDetail.id)"
            >
              <Play class="h-3 w-3" />
              从检查点恢复
            </button>
          </div>

          <!-- 每一步状态流转清单 -->
          <div v-if="selectedRunDetail.stepTraces?.length" class="space-y-2.5">
            <p class="font-semibold text-slate-700 dark:text-slate-200">状态机流转步骤</p>
            <div
              v-for="(st, i) in selectedRunDetail.stepTraces"
              :key="st.id || i"
              class="rounded-xl border border-slate-200/80 p-3.5 dark:border-slate-800"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="font-mono font-semibold text-indigo-700 dark:text-indigo-300">
                  #{{ st.stepOrder ?? i + 1 }} · {{ st.fromState }} → {{ st.toState }}
                </span>
                <span class="font-mono text-[11px] text-slate-400">{{ formatLatency(st.latencyMs) }}</span>
              </div>
              <p class="mt-1 text-slate-600 dark:text-slate-300">
                {{ st.stepName }} <span v-if="st.toolName" class="font-mono text-indigo-600">({{ st.toolName }})</span>
              </p>
              <pre
                v-if="st.inputJson && st.inputJson !== '{}'"
                class="mt-2 max-h-28 overflow-auto rounded-lg bg-slate-900 p-2.5 font-mono text-[11px] text-slate-100"
              >{{ prettyJson(st.inputJson) }}</pre>
              <pre
                v-if="st.outputJson && st.outputJson !== '{}'"
                class="mt-1.5 max-h-28 overflow-auto rounded-lg bg-[#fafbfc] p-2.5 font-mono text-[11px] text-slate-700 dark:bg-[#0d1017] dark:text-slate-300"
              >{{ prettyJson(st.outputJson) }}</pre>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
