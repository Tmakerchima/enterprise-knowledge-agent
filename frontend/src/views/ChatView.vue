<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Plus,
  Send,
  Square,
  Play,
  Trash2,
  Pencil,
  Check,
  X,
  PanelRightOpen,
  PanelRightClose,
  MessageSquare,
  Sparkles,
  AlertTriangle,
  BookOpen,
  GitBranch,
  Loader2,
  PanelLeftOpen,
  Globe
} from 'lucide-vue-next'
import { useChatStore } from '@/stores/chat'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import ApprovalCard from '@/components/ApprovalCard.vue'
import CitationTracePanel from '@/components/CitationTracePanel.vue'
import type { ChatMessage, RetrievalMode } from '@/types/api'
import { formatCostUsd, formatLatency, formatRelativeTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const chat = useChatStore()
const auth = useAuthStore()
const toast = useToastStore()

const promptInput = ref('')
const messagesContainer = ref<HTMLElement | null>(null)
const drawerOpen = ref(false)

const editingConvId = ref<string | null>(null)
const editingTitle = ref('')
const approvalBusyId = ref<string | null>(null)
const resumingRunId = ref<string | null>(null)

const GLOBAL_ADMIN_PROMPTS = [
  '公司的差旅住宿报销标准是多少？',
  'GitLab 官方手册中对远程办公和差旅报销有哪些规定？',
  'Google 商业行为准则对利益冲突和礼品收受有什么要求？',
  'Basecamp 员工手册关于年假、休假和员工福利是怎么规定的？',
  'Netflix 企业文化的核心原则和 Keeper Test 是什么？',
  '请帮我发布一条全员政策通知：2026年差旅报销标准已生效'
]

const TENANT_PROMPTS = [
  '公司的差旅住宿报销标准是多少？',
  '员工年假、病假和考勤制度是怎样的？',
  '产品售后质保期和 P1/P2/P3 SLA 响应时间是多少？',
  '帮我计算普通员工在一线城市出差3晚的住宿和餐补预算',
  '公司食堂每周三的菜单是什么？',
  '请发布一条全员政策通知：2026年差旅报销标准已生效'
]

const samplePrompts = computed(() =>
  auth.isGlobalAdmin ? GLOBAL_ADMIN_PROMPTS : TENANT_PROMPTS
)

const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.chunkCount ?? 0) - (a.chunkCount ?? 0) || a.name.localeCompare(b.name)
  )
)

const retrievalModes: RetrievalMode[] = ['HYBRID', 'VECTOR', 'KEYWORD']

function scrollToBottom() {
  void nextTick(() => {
    if (messagesContainer.value) {
      messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
    }
  })
}

watch(
  () => chat.messages.length,
  () => scrollToBottom()
)

watch(
  () => chat.messages[chat.messages.length - 1]?.content,
  () => scrollToBottom()
)

watch(
  () => route.params.conversationId,
  (nextId) => {
    const id = typeof nextId === 'string' && nextId ? nextId : null
    if (id && id !== chat.activeConversationId) {
      void chat.selectConversation(id)
    } else if (!id && chat.activeConversationId && !chat.streaming) {
      chat.startNewChat()
    }
  }
)

watch(
  () => chat.activeConversationId,
  (convId) => {
    const routeId = typeof route.params.conversationId === 'string' ? route.params.conversationId : null
    if (convId && convId !== routeId) {
      void router.replace(`/chat/${convId}`)
    }
  }
)

async function handleSend(text?: string) {
  const payload = (text ?? promptInput.value).trim()
  if (!payload || chat.streaming) return
  promptInput.value = ''
  await chat.sendMessage(payload)
}

function handleKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    void handleSend()
  }
}

function handleNewChat() {
  chat.startNewChat()
  drawerOpen.value = false
  if (route.params.conversationId) {
    void router.push('/chat')
  }
}

async function handleSelectConversation(id: string) {
  drawerOpen.value = false
  await chat.selectConversation(id)
  if (route.params.conversationId !== id) {
    void router.push(`/chat/${id}`)
  }
}

function beginRename(id: string, currentTitle: string) {
  editingConvId.value = id
  editingTitle.value = currentTitle
}

async function commitRename(id: string) {
  if (!editingTitle.value.trim()) {
    editingConvId.value = null
    return
  }
  try {
    await chat.renameConversation(id, editingTitle.value)
    toast.success('会话名称已更新')
  } catch (err) {
    toast.error('重命名失败', err instanceof Error ? err.message : undefined)
  } finally {
    editingConvId.value = null
  }
}

async function handleDeleteConversation(id: string) {
  try {
    await chat.deleteConversation(id)
    toast.success('会话已删除')
    if (route.params.conversationId === id) {
      void router.push('/chat')
    }
  } catch (err) {
    toast.error('删除会话失败', err instanceof Error ? err.message : undefined)
  }
}

async function handleInterrupt() {
  await chat.interruptActiveRun()
  toast.warning('已发送中断信号', 'Agent 任务已协作中断，可随时点击恢复继续执行')
}

async function handleResume(msg: ChatMessage) {
  if (!msg.agentRunId) return
  resumingRunId.value = msg.agentRunId
  try {
    await chat.resumeRun(msg.agentRunId, msg.id)
    toast.success('已从检查点恢复执行')
  } catch (err) {
    toast.error('恢复执行失败', err instanceof Error ? err.message : undefined)
  } finally {
    resumingRunId.value = null
  }
}

async function handleApprovalDecision(payload: {
  approvalId: string
  runId: string
  approved: boolean
  comment: string
}) {
  approvalBusyId.value = payload.approvalId
  try {
    await chat.decideApproval(payload.approvalId, payload.runId, payload.approved, payload.comment)
    toast.success(payload.approved ? '已批准并继续执行' : '已拒绝该操作')
  } catch (err) {
    toast.error('审批操作失败', err instanceof Error ? err.message : undefined)
  } finally {
    approvalBusyId.value = null
  }
}

function inspectTab(msg: ChatMessage, tab: 'citations' | 'trace') {
  chat.inspectMessage(msg)
  chat.rightPanelOpen = true
  chat.rightPanelTab = tab
}

onMounted(async () => {
  const routeConvId =
    typeof route.params.conversationId === 'string' && route.params.conversationId
      ? route.params.conversationId
      : null
  if (!routeConvId && !chat.streaming) {
    chat.startNewChat()
  }
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  await chat.fetchConversations().catch(() => {})
  if (routeConvId) {
    await chat.selectConversation(routeConvId).catch(() => {})
  }
})
</script>

<template>
  <div class="relative flex h-full overflow-hidden">
    <!-- Mobile Drawer Backdrop -->
    <div
      v-if="drawerOpen"
      class="fixed inset-0 z-20 bg-slate-950/40 md:hidden"
      @click="drawerOpen = false"
    />

    <!-- Left Conversation List Drawer -->
    <aside
      class="fixed inset-y-14 left-0 z-30 flex w-64 shrink-0 flex-col border-r border-slate-200/90 bg-white transition-transform dark:border-slate-800/90 dark:bg-[#0f1219] md:static md:inset-y-0 md:translate-x-0"
      :class="drawerOpen ? 'translate-x-0' : '-translate-x-full'"
    >
      <div class="border-b border-slate-200/80 p-3 dark:border-slate-800/80">
        <button type="button" class="btn-primary w-full justify-center text-xs" @click="handleNewChat">
          <Plus class="h-3.5 w-3.5" />
          新建知识对话
        </button>
      </div>

      <div class="flex-1 space-y-1 overflow-y-auto p-2">
        <div
          v-if="chat.conversationsLoading"
          class="flex items-center justify-center py-8 text-xs text-slate-400"
        >
          <Loader2 class="mr-1.5 h-3.5 w-3.5 animate-spin" />
          加载会话中...
        </div>

        <div
          v-else-if="chat.conversations.length === 0"
          class="px-3 py-8 text-center text-xs text-slate-400"
        >
          暂无历史对话，点击上方按钮开始提问
        </div>

        <div
          v-for="conv in chat.conversations"
          :key="conv.id"
          class="group relative flex items-center gap-2 rounded-lg px-2.5 py-2 text-xs transition-colors"
          :class="
            chat.activeConversationId === conv.id
              ? 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
              : 'text-slate-700 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800/60'
          "
        >
          <template v-if="editingConvId === conv.id">
            <input
              v-model="editingTitle"
              type="text"
              class="input-field !py-1 text-xs"
              @keyup.enter="commitRename(conv.id)"
              @keyup.esc="editingConvId = null"
            />
            <button type="button" class="text-emerald-600" @click="commitRename(conv.id)">
              <Check class="h-3.5 w-3.5" />
            </button>
            <button type="button" class="text-slate-400" @click="editingConvId = null">
              <X class="h-3.5 w-3.5" />
            </button>
          </template>
          <template v-else>
            <button
              type="button"
              class="flex min-w-0 flex-1 items-start gap-2 text-left"
              @click="handleSelectConversation(conv.id)"
            >
              <MessageSquare class="mt-0.5 h-3.5 w-3.5 shrink-0 opacity-60" />
              <div class="min-w-0 flex-1">
                <p class="truncate font-medium">{{ conv.title || '新对话' }}</p>
                <p class="mt-0.5 text-[10px] opacity-60">{{ formatRelativeTime(conv.updatedAt) }}</p>
              </div>
            </button>
            <div class="hidden shrink-0 items-center gap-0.5 group-hover:flex">
              <button
                type="button"
                class="rounded p-1 hover:bg-slate-200/70 dark:hover:bg-slate-700"
                title="重命名"
                @click.stop="beginRename(conv.id, conv.title)"
              >
                <Pencil class="h-3 w-3" />
              </button>
              <button
                type="button"
                class="rounded p-1 text-rose-500 hover:bg-rose-100 dark:hover:bg-rose-950/60"
                title="删除会话"
                @click.stop="handleDeleteConversation(conv.id)"
              >
                <Trash2 class="h-3 w-3" />
              </button>
            </div>
          </template>
        </div>
      </div>
    </aside>

    <!-- Center Chat Area -->
    <section class="flex min-w-0 flex-1 flex-col bg-white dark:bg-[#0b0d12]">
      <!-- Chat Control Bar -->
      <div
        class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/80 px-4 py-2 dark:border-slate-800/80"
      >
        <div class="flex items-center gap-2">
          <button
            type="button"
            class="btn-ghost !p-1.5 md:hidden"
            title="会话列表"
            @click="drawerOpen = true"
          >
            <PanelLeftOpen class="h-4 w-4" />
          </button>

          <div class="flex items-center gap-1 rounded-lg bg-slate-100 p-0.5 dark:bg-slate-800/80">
            <button
              v-for="mode in retrievalModes"
              :key="mode"
              type="button"
              class="rounded-md px-2 py-1 font-mono text-[11px] font-medium transition-colors"
              :class="
                chat.retrievalMode === mode
                  ? 'bg-white text-indigo-700 shadow-subtle dark:bg-[#161a24] dark:text-indigo-300'
                  : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              "
              @click="chat.retrievalMode = mode"
            >
              {{ mode }}
            </button>
          </div>

          <label class="hidden items-center gap-1.5 text-xs text-slate-500 sm:flex">
            <span>TopK</span>
            <select
              v-model.number="chat.topK"
              class="rounded-md border border-slate-200 bg-white px-1.5 py-0.5 font-mono text-xs dark:border-slate-700 dark:bg-[#161a24]"
            >
              <option :value="3">3</option>
              <option :value="5">5</option>
              <option :value="8">8</option>
              <option :value="10">10</option>
            </select>
          </label>

          <!-- GLOBAL_ADMIN ONLY: Optional Tenant Scope Selector -->
          <label
            v-if="auth.isGlobalAdmin"
            class="flex items-center gap-1.5 whitespace-nowrap text-xs text-violet-700 dark:text-violet-300"
          >
            <Globe class="h-3.5 w-3.5 shrink-0" />
            <span class="hidden whitespace-nowrap md:inline">检索范围</span>
            <select
              v-model="chat.selectedWorkspaceId"
              class="max-w-[180px] rounded-md border border-violet-200 bg-violet-50/70 px-2 py-0.5 text-xs font-medium text-violet-900 dark:border-violet-500/35 dark:bg-violet-950/40 dark:text-violet-200"
              data-testid="chat-workspace-scope"
            >
              <option value="">全部企业租户</option>
              <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                {{ ws.name }}
              </option>
            </select>
          </label>
        </div>

        <div class="flex items-center gap-2">
          <StatusBadge
            v-if="chat.streaming && chat.currentState"
            kind="agent"
            :value="chat.currentState"
            pulse
          />
          <button
            v-if="chat.streaming"
            type="button"
            class="btn-danger !py-1 text-xs"
            data-testid="interrupt-btn"
            @click="handleInterrupt"
          >
            <Square class="h-3 w-3 fill-current" />
            中断执行
          </button>
          <button
            type="button"
            class="btn-ghost !px-2 !py-1 text-xs"
            @click="chat.rightPanelOpen = !chat.rightPanelOpen"
          >
            <PanelRightClose v-if="chat.rightPanelOpen" class="h-4 w-4" />
            <PanelRightOpen v-else class="h-4 w-4" />
            <span class="hidden sm:inline">引用与轨迹</span>
          </button>
        </div>
      </div>

      <!-- Messages Feed -->
      <div ref="messagesContainer" class="flex-1 overflow-y-auto px-4 py-6 sm:px-6">
        <!-- Loading Messages -->
        <div
          v-if="chat.messagesLoading"
          class="flex h-full items-center justify-center text-sm text-slate-400"
        >
          <Loader2 class="mr-2 h-4 w-4 animate-spin" />
          加载对话记录...
        </div>

        <!-- Empty Welcome + Sample Prompts -->
        <div
          v-else-if="chat.messages.length === 0"
          class="mx-auto flex h-full max-w-2xl flex-col items-center justify-center text-center"
        >
          <div
            class="flex h-12 w-12 items-center justify-center rounded-2xl bg-gradient-to-br from-indigo-600 to-violet-600 text-white shadow-card"
          >
            <Sparkles class="h-6 w-6" />
          </div>
          <h2 class="mt-4 text-xl font-semibold text-slate-900 dark:text-white">
            企业级知识库 AI Agent
          </h2>
          <p class="mt-1.5 max-w-lg text-xs leading-relaxed text-slate-500 dark:text-slate-400">
            基于您所在工作区和部门权限实时检索企业政策文档，所有事实回答均附可验证引用来源；无法确认时将明确告知，绝不编造。
          </p>

          <div class="mt-6 grid w-full gap-2.5 sm:grid-cols-2" data-testid="sample-prompt-chips">
            <button
              v-for="sample in samplePrompts"
              :key="sample"
              type="button"
              class="card p-3.5 text-left text-xs font-medium text-slate-700 transition-all hover:border-indigo-400 hover:bg-indigo-50/40 dark:text-slate-200 dark:hover:border-indigo-500/50 dark:hover:bg-indigo-500/10"
              @click="handleSend(sample)"
            >
              <span class="line-clamp-2 leading-relaxed">{{ sample }}</span>
            </button>
          </div>
        </div>

        <!-- Conversation Messages -->
        <div v-else class="mx-auto max-w-3xl space-y-5">
          <div
            v-for="msg in chat.messages"
            :key="msg.id"
            class="flex flex-col"
            :class="msg.role === 'USER' ? 'items-end' : 'items-start'"
          >
            <!-- User Bubble -->
            <div
              v-if="msg.role === 'USER'"
              class="max-w-[85%] rounded-2xl rounded-br-sm bg-indigo-600 px-4 py-2.5 text-sm leading-relaxed text-white shadow-subtle dark:bg-indigo-500"
            >
              {{ msg.content }}
            </div>

            <!-- Assistant Message Card -->
            <div v-else class="w-full space-y-2.5">
              <div class="flex flex-wrap items-center gap-2">
                <div
                  class="flex h-6 w-6 items-center justify-center rounded-md bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
                >
                  <Sparkles class="h-3.5 w-3.5" />
                </div>
                <span class="text-xs font-semibold text-slate-700 dark:text-slate-200">
                  Knowledge Agent
                </span>
                <StatusBadge
                  v-if="msg.agentState"
                  kind="agent"
                  :value="msg.agentState"
                  :pulse="msg.streaming"
                />
                <span
                  v-if="msg.grounded === true"
                  class="badge bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300"
                >
                  已溯源 Grounded
                </span>
              </div>

              <!-- Ungrounded / Uncertainty Callout Banner -->
              <div
                v-if="msg.grounded === false && !msg.streaming"
                class="flex items-start gap-2.5 rounded-xl border border-amber-200 bg-amber-50/80 px-3.5 py-2.5 text-xs text-amber-900 dark:border-amber-800/70 dark:bg-amber-950/30 dark:text-amber-200"
                data-testid="ungrounded-banner"
              >
                <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-amber-600 dark:text-amber-400" />
                <div>
                  <p class="font-semibold">证据不足 / 未命中授权知识库条款（防幻觉保护已触发）</p>
                  <p class="mt-0.5 opacity-90">
                    现有您有权限访问的企业文档中未找到足够置信度的依据，请勿将猜测内容作为正式制度执行。
                  </p>
                </div>
              </div>

              <!-- Error Banner -->
              <div
                v-if="msg.error"
                class="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs text-rose-700 dark:border-rose-900/70 dark:bg-rose-950/40 dark:text-rose-300"
              >
                {{ msg.error }}
              </div>

              <!-- Markdown Body -->
              <div class="card p-4">
                <div
                  v-if="msg.streaming && !msg.content"
                  class="flex items-center gap-2 text-xs text-slate-500"
                >
                  <Loader2 class="h-3.5 w-3.5 animate-spin text-indigo-500" />
                  <span>{{ chat.currentStepMessage || `正在执行状态机步骤：${msg.agentState || 'PLANNING'}...` }}</span>
                </div>
                <MarkdownRenderer
                  v-else
                  :content="msg.content"
                  @citation-click="(idx) => chat.focusCitation(idx, msg)"
                />
              </div>

              <!-- Interrupt -> Resume Action Bar -->
              <div
                v-if="msg.agentState === 'INTERRUPTED' && msg.agentRunId"
                class="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-xs dark:border-slate-800 dark:bg-[#141822]"
              >
                <span class="text-slate-600 dark:text-slate-300">
                  本次 Agent 任务已在检查点安全中断，可从断点恢复执行。
                </span>
                <button
                  type="button"
                  class="btn-primary !py-1 text-xs"
                  :disabled="resumingRunId === msg.agentRunId"
                  data-testid="resume-btn"
                  @click="handleResume(msg)"
                >
                  <Loader2 v-if="resumingRunId === msg.agentRunId" class="h-3 w-3 animate-spin" />
                  <Play v-else class="h-3 w-3" />
                  恢复执行 Resume
                </button>
              </div>

              <!-- Interactive Human Approval Card -->
              <ApprovalCard
                v-if="msg.pendingApproval"
                :approval="msg.pendingApproval"
                :can-approve="auth.isAdmin"
                :busy="approvalBusyId === msg.pendingApproval.id"
                @decide="handleApprovalDecision"
              />

              <!-- Message Footer Meta & Inspector Triggers -->
              <div class="flex flex-wrap items-center gap-3 text-[11px] text-slate-500 dark:text-slate-400">
                <button
                  v-if="msg.citations?.length"
                  type="button"
                  class="inline-flex items-center gap-1 font-medium text-indigo-600 hover:underline dark:text-indigo-400"
                  @click="inspectTab(msg, 'citations')"
                >
                  <BookOpen class="h-3 w-3" />
                  {{ msg.citations.length }} 条引用来源
                </button>
                <button
                  v-if="msg.agentRunId || msg.stepTraces?.length"
                  type="button"
                  class="inline-flex items-center gap-1 font-medium text-slate-600 hover:text-indigo-600 dark:text-slate-400 dark:hover:text-indigo-400"
                  @click="inspectTab(msg, 'trace')"
                >
                  <GitBranch class="h-3 w-3" />
                  查看 Agent Trace
                </button>
                <span v-if="msg.latencyMs != null" class="font-mono">
                  {{ formatLatency(msg.latencyMs) }}
                </span>
                <span v-if="msg.usage?.totalTokens != null" class="font-mono">
                  {{ msg.usage.totalTokens }} tok
                </span>
                <span v-if="msg.usage?.estimatedCostUsd != null" class="font-mono">
                  {{ formatCostUsd(msg.usage.estimatedCostUsd) }}
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- Input Composer -->
      <div class="border-t border-slate-200/80 bg-white px-4 py-3 dark:border-slate-800/80 dark:bg-[#0f1219]">
        <form class="mx-auto max-w-3xl" @submit.prevent="handleSend()">
          <div
            class="flex items-end gap-2 rounded-xl border border-slate-200 bg-slate-50/70 p-2 transition-all focus-within:border-indigo-500 focus-within:bg-white focus-within:ring-2 focus-within:ring-indigo-500/20 dark:border-slate-700/90 dark:bg-[#141822] dark:focus-within:border-indigo-400 dark:focus-within:bg-[#161a24]"
          >
            <textarea
              v-model="promptInput"
              rows="2"
              class="max-h-40 min-h-[44px] flex-1 resize-none bg-transparent px-2 py-1 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none dark:text-slate-100"
              placeholder="输入企业制度问题、差旅预算计算，或发起政策通知流程... (Enter 发送，Shift+Enter 换行)"
              :disabled="chat.streaming"
              @keydown="handleKeydown"
            />
            <button
              v-if="chat.streaming"
              type="button"
              class="btn-danger shrink-0"
              @click="handleInterrupt"
            >
              <Square class="h-3.5 w-3.5 fill-current" />
              停止
            </button>
            <button
              v-else
              type="submit"
              class="btn-primary shrink-0"
              :disabled="!promptInput.trim()"
            >
              <Send class="h-3.5 w-3.5" />
              发送
            </button>
          </div>
        </form>
      </div>
    </section>

    <!-- Right Citation & Agent Trace Panel -->
    <div
      v-if="chat.rightPanelOpen"
      class="hidden w-[360px] shrink-0 lg:block xl:w-[400px]"
    >
      <CitationTracePanel
        :tab="chat.rightPanelTab"
        :citations="chat.activeCitations"
        :steps="chat.activeTraceSteps"
        :selected-citation-index="chat.selectedCitationIndex"
        :run-meta="chat.activeRunMeta"
        @update:tab="(v) => (chat.rightPanelTab = v)"
        @close="chat.rightPanelOpen = false"
      />
    </div>
  </div>
</template>
