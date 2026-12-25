<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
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
import { adminApi, agentApi, conversationsApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import StatusBadge from '@/components/StatusBadge.vue'
import ApprovalCard from '@/components/ApprovalCard.vue'
import type {
  AgentRunDetail,
  AgentRunSummary,
  ApprovalRequest,
  Conversation,
  RetrievalLogItem
} from '@/types/api'
import {
  formatCostUsd,
  formatDateTime,
  formatLatency,
  formatScore,
  generateIdempotencyKey
} from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const toast = useToastStore()

type HistoryTab = 'conversations' | 'logs' | 'runs'
const activeTab = ref<HistoryTab>(
  route.query.tab === 'logs' || route.query.tab === 'runs'
    ? (route.query.tab as HistoryTab)
    : 'conversations'
)

const loading = ref(false)
const conversations = ref<Conversation[]>([])
const retrievalLogs = ref<RetrievalLogItem[]>([])
const agentRuns = ref<AgentRunSummary[]>([])
const approvals = ref<ApprovalRequest[]>([])

const selectedRunDetail = ref<AgentRunDetail | null>(null)
const runDetailLoading = ref(false)
const decidingId = ref<string | null>(null)

watch(activeTab, (tab) => {
  void router.replace({ query: { tab } })
  void loadCurrentTab()
})

async function loadCurrentTab() {
  loading.value = true
  try {
    if (activeTab.value === 'conversations') {
      conversations.value = await conversationsApi.list()
    } else if (activeTab.value === 'logs') {
      retrievalLogs.value = await adminApi.retrievalLogs()
    } else {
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

async function deleteConv(id: string) {
  try {
    await conversationsApi.remove(id)
    conversations.value = conversations.value.filter((c) => c.id !== id)
    toast.success('会话已删除')
  } catch (err) {
    toast.error('删除失败', err instanceof Error ? err.message : undefined)
  }
}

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

async function handleResumeRun(runId: string) {
  try {
    await agentApi.resumeRun(runId, generateIdempotencyKey('hist-resume'))
    toast.success('任务已从检查点恢复完成')
    await inspectRun(runId)
    await loadCurrentTab()
  } catch (err) {
    toast.error('恢复失败', err instanceof Error ? err.message : undefined)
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

function prettyJson(raw?: string | null): string {
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

onMounted(() => {
  void loadCurrentTab()
})
</script>

<template>
  <div class="mx-auto max-w-7xl space-y-5 p-4 sm:p-6">
    <!-- Top Tabs & Refresh -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex flex-wrap rounded-lg bg-slate-200/70 p-1 dark:bg-slate-800/80">
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-all"
          :class="
            activeTab === 'conversations'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'conversations'"
        >
          <MessageSquare class="h-3.5 w-3.5" />
          会话历史
        </button>
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-all"
          :class="
            activeTab === 'logs'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'logs'"
        >
          <SearchCheck class="h-3.5 w-3.5" />
          检索审计日志
        </button>
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-all"
          :class="
            activeTab === 'runs'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'runs'"
        >
          <GitBranch class="h-3.5 w-3.5" />
          Agent 运行与人工审批
        </button>
      </div>

      <button type="button" class="btn-secondary !py-1.5 text-xs" :disabled="loading" @click="loadCurrentTab">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        刷新
      </button>
    </div>

    <!-- TAB A: Conversation History -->
    <div v-if="activeTab === 'conversations'" class="card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/80 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-[#141822]"
          >
            <tr>
              <th class="px-5 py-3">对话标题</th>
              <th class="px-4 py-3">消息数</th>
              <th class="px-4 py-3">最近更新</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/80">
            <tr v-if="conversations.length === 0">
              <td colspan="4" class="px-5 py-12 text-center text-slate-400">暂无历史会话记录</td>
            </tr>
            <tr
              v-for="conv in conversations"
              :key="conv.id"
              class="hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
            >
              <td class="px-5 py-3.5 font-medium text-slate-900 dark:text-slate-100">
                {{ conv.title || '未命名会话' }}
              </td>
              <td class="px-4 py-3.5 font-mono text-slate-500">
                {{ conv.messageCount ?? '—' }}
              </td>
              <td class="px-4 py-3.5 font-mono text-[11px] text-slate-500">
                {{ formatDateTime(conv.updatedAt) }}
              </td>
              <td class="px-5 py-3.5 text-right">
                <div class="inline-flex items-center gap-1.5">
                  <RouterLink :to="`/chat/${conv.id}`" class="btn-secondary !px-2.5 !py-1 text-xs">
                    <ExternalLink class="h-3 w-3" />
                    打开对话
                  </RouterLink>
                  <button
                    type="button"
                    class="btn-ghost !p-1.5 text-rose-500 hover:bg-rose-50 dark:hover:bg-rose-950/50"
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

    <!-- TAB B: Retrieval Logs -->
    <div v-else-if="activeTab === 'logs'" class="card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/80 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-[#141822]"
          >
            <tr>
              <th class="px-5 py-3">检索查询</th>
              <th class="px-4 py-3">模式</th>
              <th class="px-4 py-3">最高分</th>
              <th class="px-4 py-3">命中数</th>
              <th class="px-4 py-3">耗时</th>
              <th class="px-4 py-3">用户</th>
              <th class="px-5 py-3">时间</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/80">
            <tr v-if="retrievalLogs.length === 0">
              <td colspan="7" class="px-5 py-12 text-center text-slate-400">暂无检索日志</td>
            </tr>
            <tr
              v-for="log in retrievalLogs"
              :key="log.id"
              class="hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
            >
              <td class="max-w-sm truncate px-5 py-3.5 font-medium text-slate-900 dark:text-slate-100" :title="log.query">
                {{ log.query }}
              </td>
              <td class="px-4 py-3.5">
                <StatusBadge kind="mode" :value="log.mode" />
              </td>
              <td class="px-4 py-3.5 font-mono text-emerald-700 dark:text-emerald-400">
                {{ formatScore(log.topScore) }}
              </td>
              <td class="px-4 py-3.5 font-mono text-slate-700 dark:text-slate-300">
                {{ log.resultCount }}
              </td>
              <td class="px-4 py-3.5 font-mono text-slate-500">
                {{ formatLatency(log.latencyMs) }}
              </td>
              <td class="px-4 py-3.5 font-mono text-[11px] text-slate-500">
                {{ log.userEmail || '—' }}
              </td>
              <td class="px-5 py-3.5 font-mono text-[11px] text-slate-500">
                {{ formatDateTime(log.createdAt) }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- TAB C: Agent Runs & Approvals -->
    <div v-else class="space-y-6">
      <!-- Approvals Queue -->
      <div class="card p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
          人工审批记录 (Human-in-the-Loop Approvals · {{ approvals.length }})
        </h3>
        <p class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
          所有触发敏感外部工具（如 publish_policy_notice）的 Agent 运行将暂停在此等待管理员决策。
        </p>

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

      <!-- Agent Runs Table -->
      <div class="card overflow-hidden">
        <div class="border-b border-slate-200/80 px-5 py-3.5 dark:border-slate-800/80">
          <h3 class="text-sm font-semibold text-slate-900 dark:text-white">
            Agent 状态机执行历史 ({{ agentRuns.length }})
          </h3>
        </div>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-xs">
            <thead
              class="border-b border-slate-200/80 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-[#141822]"
            >
              <tr>
                <th class="px-5 py-3">用户指令</th>
                <th class="px-4 py-3">状态机状态</th>
                <th class="px-4 py-3">依据状态</th>
                <th class="px-4 py-3">耗时</th>
                <th class="px-4 py-3">创建时间</th>
                <th class="px-5 py-3 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 dark:divide-slate-800/80">
              <tr v-if="agentRuns.length === 0">
                <td colspan="6" class="px-5 py-12 text-center text-slate-400">暂无 Agent 运行记录</td>
              </tr>
              <tr
                v-for="run in agentRuns"
                :key="run.id"
                class="hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
              >
                <td class="max-w-xs truncate px-5 py-3.5 font-medium text-slate-900 dark:text-slate-100">
                  {{ run.userMessage }}
                </td>
                <td class="px-4 py-3.5">
                  <StatusBadge kind="agent" :value="run.state" />
                </td>
                <td class="px-4 py-3.5">
                  <span
                    v-if="run.grounded === true"
                    class="text-emerald-600 dark:text-emerald-400"
                  >
                    Grounded
                  </span>
                  <span
                    v-else-if="run.grounded === false"
                    class="text-amber-600 dark:text-amber-400"
                  >
                    Ungrounded
                  </span>
                  <span v-else class="text-slate-400">—</span>
                </td>
                <td class="px-4 py-3.5 font-mono text-slate-500">
                  {{ formatLatency(run.latencyMs) }}
                </td>
                <td class="px-4 py-3.5 font-mono text-[11px] text-slate-500">
                  {{ formatDateTime(run.createdAt) }}
                </td>
                <td class="px-5 py-3.5 text-right">
                  <div class="inline-flex items-center gap-1">
                    <button
                      type="button"
                      class="btn-secondary !px-2 !py-1 text-xs"
                      @click="inspectRun(run.id)"
                    >
                      <Eye class="h-3.5 w-3.5" />
                      Trace
                    </button>
                    <button
                      v-if="run.state === 'INTERRUPTED'"
                      type="button"
                      class="btn-primary !px-2 !py-1 text-xs"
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

    <!-- Run Detail Modal -->
    <div
      v-if="selectedRunDetail || runDetailLoading"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4 backdrop-blur-xs"
      @click.self="selectedRunDetail = null"
    >
      <div class="card flex max-h-[85vh] w-full max-w-3xl flex-col overflow-hidden">
        <div
          class="flex items-center justify-between border-b border-slate-200 px-5 py-3.5 dark:border-slate-800"
        >
          <div class="flex items-center gap-2">
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">Agent 执行轨迹详情</h3>
            <StatusBadge v-if="selectedRunDetail" kind="agent" :value="selectedRunDetail.state" />
          </div>
          <button type="button" class="btn-ghost !p-1" @click="selectedRunDetail = null">
            <X class="h-4 w-4" />
          </button>
        </div>

        <div v-if="runDetailLoading" class="flex items-center justify-center py-14 text-xs text-slate-400">
          <Loader2 class="mr-2 h-4 w-4 animate-spin" />
          加载轨迹中...
        </div>

        <div v-else-if="selectedRunDetail" class="flex-1 space-y-4 overflow-y-auto p-5 text-xs">
          <div class="grid gap-3 rounded-xl bg-slate-50 p-3.5 dark:bg-[#0b0d12] sm:grid-cols-4">
            <div>
              <p class="text-[10px] text-slate-500">Run ID</p>
              <p class="mt-0.5 font-mono font-semibold">{{ selectedRunDetail.id.slice(0, 12) }}</p>
            </div>
            <div>
              <p class="text-[10px] text-slate-500">耗时</p>
              <p class="mt-0.5 font-mono font-semibold">{{ formatLatency(selectedRunDetail.latencyMs) }}</p>
            </div>
            <div>
              <p class="text-[10px] text-slate-500">Token 用量</p>
              <p class="mt-0.5 font-mono font-semibold">
                {{ selectedRunDetail.usage?.totalTokens ?? '—' }}
              </p>
            </div>
            <div>
              <p class="text-[10px] text-slate-500">估算成本</p>
              <p class="mt-0.5 font-mono font-semibold">
                {{ formatCostUsd(selectedRunDetail.usage?.estimatedCostUsd) }}
              </p>
            </div>
          </div>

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

          <div v-if="selectedRunDetail.stepTraces?.length" class="space-y-2.5">
            <p class="font-semibold text-slate-700 dark:text-slate-200">状态机流转步骤</p>
            <div
              v-for="(st, i) in selectedRunDetail.stepTraces"
              :key="st.id || i"
              class="rounded-lg border border-slate-200/80 p-3 dark:border-slate-800"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="font-mono font-semibold text-indigo-700 dark:text-indigo-300">
                  #{{ st.stepOrder ?? i + 1 }} · {{ st.fromState }} → {{ st.toState }}
                </span>
                <span class="font-mono text-[11px] text-slate-500">{{ formatLatency(st.latencyMs) }}</span>
              </div>
              <p class="mt-1 text-slate-600 dark:text-slate-300">
                {{ st.stepName }} <span v-if="st.toolName" class="font-mono text-indigo-600">({{ st.toolName }})</span>
              </p>
              <pre
                v-if="st.inputJson && st.inputJson !== '{}'"
                class="mt-2 max-h-28 overflow-auto rounded bg-slate-900 p-2 font-mono text-[11px] text-slate-100"
              >{{ prettyJson(st.inputJson) }}</pre>
              <pre
                v-if="st.outputJson && st.outputJson !== '{}'"
                class="mt-1.5 max-h-28 overflow-auto rounded bg-slate-100 p-2 font-mono text-[11px] text-slate-700 dark:bg-[#0b0d12] dark:text-slate-300"
              >{{ prettyJson(st.outputJson) }}</pre>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
