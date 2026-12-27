<script setup lang="ts">
// 引入 Vue 的计算属性、DOM 更新等待、挂载钩子、响应式变量和监听器
import { computed, nextTick, onMounted, ref, watch } from 'vue'
// 引入当前路由读取和路由跳转工具
import { useRoute, useRouter } from 'vue-router'
// 引入对话页面所需的全部简洁线性图标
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
  PanelLeftClose,
  SlidersHorizontal,
  Globe
} from 'lucide-vue-next'
// 引入管理对话、流式回答与轨迹的全局仓库
import { useChatStore } from '@/stores/chat'
// 引入登录用户与租户列表仓库
import { useAuthStore } from '@/stores/auth'
// 引入右上角轻提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入支持 [1][2] 点击角标的 Markdown 渲染组件
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
// 引入 Codex / Antigravity 风格实时思考与执行步骤组件
import ThinkingStepsCard from '@/components/ThinkingStepsCard.vue'
// 引入统一状态小徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入敏感操作人工审批交互卡片
import ApprovalCard from '@/components/ApprovalCard.vue'
// 引入右侧引用原文与 Agent 轨迹抽屉
import CitationTracePanel from '@/components/CitationTracePanel.vue'
// 引入消息对象和检索模式的数据类型
import type { ChatMessage, RetrievalMode } from '@/types/api'
// 引入花费、耗时和相对时间格式化工具
import { formatCostUsd, formatLatency, formatRelativeTime } from '@/utils/format'

// 读取网址参数（例如 /chat/123 里的会话编号）
const route = useRoute()
// 拿到页面跳转遥控器
const router = useRouter()
// 拿到聊天状态仓库
const chat = useChatStore()
// 拿到用户身份与租户信息仓库
const auth = useAuthStore()
// 拿到消息提示气泡仓库
const toast = useToastStore()

// 输入框里用户正在敲的问题文字
const promptInput = ref('')
// 绑定消息列表滚动容器，方便新消息出来时自动滚到底部
const messagesContainer = ref<HTMLElement | null>(null)
// 左侧历史会话抽屉默认收起，让眼睛只聚焦中间单一阅读画布
const drawerOpen = ref(false)
// 顶部高级检索选项（模式/TopK/租户范围）默认折叠，需要时一键展开
const optionsOpen = ref(false)

// 正在重命名的会话 ID
const editingConvId = ref<string | null>(null)
// 重命名输入框里的临时新标题
const editingTitle = ref('')
// 正在提交人工审批的审批单 ID，避免重复连点
const approvalBusyId = ref<string | null>(null)
// 正在恢复断点执行的 Agent 运行 ID
const resumingRunId = ref<string | null>(null)

// 全球管理员看到的 4 个精选跨企业开场问题（干净克制，不刷屏）
const GLOBAL_ADMIN_PROMPTS = [
  'GitLab 官方手册中对远程办公和差旅报销有哪些规定？',
  'Google 商业行为准则对利益冲突和礼品收受有什么要求？',
  'Basecamp 员工手册关于年假、休假和员工福利是怎么规定的？',
  'Netflix 企业文化的核心原则和 Keeper Test 是什么？'
]

// 独立企业租户员工看到的 3 个专注本公司制度的开场问题
const TENANT_PROMPTS = [
  '公司的差旅住宿报销标准是多少？',
  '员工年假、病假和考勤制度是怎样的？',
  '产品售后质保期和 P1/P2/P3 SLA 响应时间是多少？'
]

// 按当前账号身份自动挑选对应的开场建议问题
const samplePrompts = computed(() =>
  auth.isGlobalAdmin ? GLOBAL_ADMIN_PROMPTS : TENANT_PROMPTS
)

// 把全部企业租户按知识切片数从多到少排好序，供全球管理员筛选
const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.chunkCount ?? 0) - (a.chunkCount ?? 0) || a.name.localeCompare(b.name)
  )
)

// 支持切换的三种知识库检索模式
const retrievalModes: RetrievalMode[] = ['HYBRID', 'VECTOR', 'KEYWORD']

// 把消息列表平滑滚到最底部，确保看到 AI 刚吐出来的最新字
function scrollToBottom() {
  void nextTick(() => {
    // 只有滚动容器已经挂载到页面上才操作滚动条
    if (messagesContainer.value) {
      messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
    }
  })
}

// 只要消息总数增加了，就自动滚到底部
watch(
  () => chat.messages.length,
  () => scrollToBottom()
)

// AI 流式打字不断追加正文时，也跟着滚到底部
watch(
  () => chat.messages[chat.messages.length - 1]?.content,
  () => scrollToBottom()
)

// 监听网址上的会话编号变化，切到对应历史会话或空白新对话
watch(
  () => route.params.conversationId,
  (nextId) => {
    // 提取干净的会话 ID 字符串
    const id = typeof nextId === 'string' && nextId ? nextId : null
    // 切换到了别的已有会话就去后端拉取消息记录
    if (id && id !== chat.activeConversationId) {
      void chat.selectConversation(id)
    } else if (!id && chat.activeConversationId && !chat.streaming) {
      // 回到 /chat 且没有在流式生成时开启干净新对话
      chat.startNewChat()
    }
  }
)

// 当新对话第一次拿到后端分配的会话 ID 时，悄悄同步到浏览器地址栏
watch(
  () => chat.activeConversationId,
  (convId) => {
    // 拿到当前地址栏里的会话编号
    const routeId = typeof route.params.conversationId === 'string' ? route.params.conversationId : null
    // 地址栏还没更新成最新会话编号时静默替换
    if (convId && convId !== routeId) {
      void router.replace(`/chat/${convId}`)
    }
  }
)

// 发送一条提问给后端 AI Agent，并启动实时打字流
async function handleSend(text?: string) {
  // 优先用点中的建议问题，否则取输入框内容
  const payload = (text ?? promptInput.value).trim()
  // 内容为空或上一条还在生成中就不重复发
  if (!payload || chat.streaming) return
  // 清空输入框，准备下一句提问
  promptInput.value = ''
  // 交给聊天仓库走 SSE 流式接口
  await chat.sendMessage(payload)
}

// 在输入框按回车直接发送，按 Shift+回车 才换行
function handleKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey) {
    // 阻止默认的换行行为
    e.preventDefault()
    // 触发发送提问
    void handleSend()
  }
}

// 开启一段全新的空白对话并收起左侧会话抽屉
function handleNewChat() {
  // 清空当前消息列表和流式状态
  chat.startNewChat()
  // 自动收起左侧历史抽屉，保持画布安静
  drawerOpen.value = false
  // 如果网址还停留在旧会话 ID，切回 /chat
  if (route.params.conversationId) {
    void router.push('/chat')
  }
}

// 在左侧历史抽屉里点选某条历史会话
async function handleSelectConversation(id: string) {
  // 选中后收起抽屉，把空间还给阅读区
  drawerOpen.value = false
  // 拉取该会话的全部历史问答
  await chat.selectConversation(id)
  // 同步更新网址里的会话编号
  if (route.params.conversationId !== id) {
    void router.push(`/chat/${id}`)
  }
}

// 点击小铅笔按钮进入会话重命名模式
function beginRename(id: string, currentTitle: string) {
  // 记录哪条会话正在改名
  editingConvId.value = id
  // 把旧标题先填进输入框方便修改
  editingTitle.value = currentTitle
}

// 保存修改后的会话新标题
async function commitRename(id: string) {
  // 标题改空了就直接退出编辑不保存
  if (!editingTitle.value.trim()) {
    editingConvId.value = null
    return
  }
  try {
    // 调用后端接口保存新名称
    await chat.renameConversation(id, editingTitle.value)
    // 弹出轻提示告诉用户保存成功
    toast.success('会话名称已更新')
  } catch (err) {
    // 失败时弹出错误说明
    toast.error('重命名失败', err instanceof Error ? err.message : undefined)
  } finally {
    // 不管成功失败都关闭编辑输入框
    editingConvId.value = null
  }
}

// 删除一条不需要的历史会话
async function handleDeleteConversation(id: string) {
  try {
    // 请求后端删除会话和消息
    await chat.deleteConversation(id)
    // 提示删除成功
    toast.success('会话已删除')
    // 如果删掉的是当前正看着的会话，跳回干净的 /chat
    if (route.params.conversationId === id) {
      void router.push('/chat')
    }
  } catch (err) {
    // 删除出错时给出温和提示
    toast.error('删除会话失败', err instanceof Error ? err.message : undefined)
  }
}

// 中途喊停：给后端发协作中断信号并断开当前流式连接
async function handleInterrupt() {
  // 通知后端保存检查点并停下
  await chat.interruptActiveRun()
  // 提示用户随时可以点击恢复继续
  toast.warning('已中断执行', '可随时点击“恢复执行”从断点继续')
}

// 让之前中断的 Agent 任务从保存的检查点继续跑完
async function handleResume(msg: ChatMessage) {
  // 没有运行编号就无法恢复
  if (!msg.agentRunId) return
  // 标记当前这条正在恢复，防止重复点击
  resumingRunId.value = msg.agentRunId
  try {
    // 调用后端恢复接口
    await chat.resumeRun(msg.agentRunId, msg.id)
    // 提示恢复完成
    toast.success('已从检查点恢复执行')
  } catch (err) {
    // 恢复失败时提示原因
    toast.error('恢复执行失败', err instanceof Error ? err.message : undefined)
  } finally {
    // 释放恢复按钮加载态
    resumingRunId.value = null
  }
}

// 提交管理员在审批卡片上做出的“批准”或“拒绝”决定
async function handleApprovalDecision(payload: {
  approvalId: string
  runId: string
  approved: boolean
  comment: string
}) {
  // 锁定当前审批单的按钮防止连点
  approvalBusyId.value = payload.approvalId
  try {
    // 发送审批决定并刷新对应 Agent 回答
    await chat.decideApproval(payload.approvalId, payload.runId, payload.approved, payload.comment)
    // 给出操作结果提示
    toast.success(payload.approved ? '已批准并继续执行' : '已拒绝该操作')
  } catch (err) {
    // 提交失败时提示原因
    toast.error('审批操作失败', err instanceof Error ? err.message : undefined)
  } finally {
    // 解除锁定状态
    approvalBusyId.value = null
  }
}

// 点击消息底部的“引用”或“轨迹”按钮时，打开右侧抽屉并切到对应页签
function inspectTab(msg: ChatMessage, tab: 'citations' | 'trace') {
  // 把这条消息的引用和步骤轨迹装进右侧抽屉
  chat.inspectMessage(msg)
  // 展开右侧抽屉
  chat.rightPanelOpen = true
  // 切换到用户想看的那个页签
  chat.rightPanelTab = tab
}

// 页面刚打开时先重置安静默认布局，再加载历史会话与可选租户列表
onMounted(async () => {
  // 默认收起右侧引用与轨迹抽屉，保持单一专注对话画布
  chat.rightPanelOpen = false
  // 取出网址上可能带着的历史会话 ID
  const routeConvId =
    typeof route.params.conversationId === 'string' && route.params.conversationId
      ? route.params.conversationId
      : null
  // 如果进入空白 /chat 且没有在发消息，同步清空旧消息避免慢网竞态
  if (!routeConvId && !chat.streaming) {
    chat.startNewChat()
  }
  // 全球管理员额外拉取全部企业租户列表供范围筛选
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  // 加载左侧历史会话清单
  await chat.fetchConversations().catch(() => {})
  // 如果网址指定了具体会话 ID，就加载那段历史对话
  if (routeConvId) {
    await chat.selectConversation(routeConvId).catch(() => {})
  }
})
</script>

<template>
  <!-- 安静专注的对话工作区：默认只有中间单列阅读画布，左右抽屉按需一键展开 -->
  <div class="relative flex h-full overflow-hidden bg-[#fafbfc] dark:bg-[#0d1017]">
    <!-- 左侧历史会话抽屉打开时的轻柔背景遮罩 -->
    <div
      v-if="drawerOpen"
      class="fixed inset-0 z-20 bg-slate-950/30 backdrop-blur-xs lg:hidden"
      @click="drawerOpen = false"
    />

    <!-- 可收起的左侧历史会话列表抽屉 -->
    <aside
      v-if="drawerOpen"
      class="fixed inset-y-14 left-0 z-30 flex w-64 shrink-0 flex-col border-r border-slate-200/80 bg-white dark:border-slate-800/80 dark:bg-[#111520] lg:static lg:inset-y-0"
      data-testid="conversation-drawer"
    >
      <!-- 抽屉顶部：新建对话按钮和收起图标 -->
      <div class="flex items-center gap-2 border-b border-slate-200/70 p-3 dark:border-slate-800/80">
        <!-- 新建对话主按钮 -->
        <button type="button" class="btn-primary flex-1 justify-center !py-1.5 text-xs" @click="handleNewChat">
          <Plus class="h-3.5 w-3.5" />
          新建对话
        </button>
        <!-- 收起历史抽屉按钮 -->
        <button
          type="button"
          class="btn-ghost !p-1.5"
          title="收起历史列表"
          @click="drawerOpen = false"
        >
          <PanelLeftClose class="h-4 w-4" />
        </button>
      </div>

      <!-- 历史会话滚动清单 -->
      <div class="flex-1 space-y-1 overflow-y-auto p-2.5">
        <!-- 加载中、空状态与会话列表互斥展示 -->
        <div
          v-if="chat.conversationsLoading"
          class="flex items-center justify-center py-8 text-xs text-slate-400"
        >
          <Loader2 class="mr-1.5 h-3.5 w-3.5 animate-spin" />
          加载中...
        </div>
        <div
          v-else-if="chat.conversations.length === 0"
          class="px-3 py-10 text-center text-xs text-slate-400"
        >
          暂无历史对话
        </div>
        <div
          v-for="conv in chat.conversations"
          v-else
          :key="conv.id"
          class="group relative flex items-center gap-2 rounded-xl px-2.5 py-2 text-xs transition-colors"
          :class="
            chat.activeConversationId === conv.id
              ? 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
              : 'text-slate-600 hover:bg-slate-100/80 dark:text-slate-300 dark:hover:bg-slate-800/60'
          "
        >
          <!-- 重命名状态显示输入框，普通状态显示会话标题与快捷操作 -->
          <template v-if="editingConvId === conv.id">
            <!-- 会话新标题输入框 -->
            <input
              v-model="editingTitle"
              type="text"
              class="input-field !py-1 text-xs"
              @keyup.enter="commitRename(conv.id)"
              @keyup.esc="editingConvId = null"
            />
            <!-- 确认保存图标 -->
            <button type="button" class="text-emerald-600" @click="commitRename(conv.id)">
              <Check class="h-3.5 w-3.5" />
            </button>
            <!-- 取消重命名图标 -->
            <button type="button" class="text-slate-400" @click="editingConvId = null">
              <X class="h-3.5 w-3.5" />
            </button>
          </template>
          <template v-else>
            <!-- 点击整行切换到该历史对话 -->
            <button
              type="button"
              class="flex min-w-0 flex-1 items-start gap-2 text-left"
              @click="handleSelectConversation(conv.id)"
            >
              <MessageSquare class="mt-0.5 h-3.5 w-3.5 shrink-0 opacity-50" />
              <div class="min-w-0 flex-1">
                <p class="truncate font-medium">{{ conv.title || '新对话' }}</p>
                <p class="mt-0.5 text-[10px] opacity-60">{{ formatRelativeTime(conv.updatedAt) }}</p>
              </div>
            </button>
            <!-- 鼠标悬停才浮现的重命名和删除小图标 -->
            <div class="hidden shrink-0 items-center gap-0.5 group-hover:flex">
              <button
                type="button"
                class="rounded-md p-1 hover:bg-slate-200/70 dark:hover:bg-slate-700"
                title="重命名"
                @click.stop="beginRename(conv.id, conv.title)"
              >
                <Pencil class="h-3 w-3" />
              </button>
              <button
                type="button"
                class="rounded-md p-1 text-rose-500 hover:bg-rose-100 dark:hover:bg-rose-950/60"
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

    <!-- 中间主对话画布：极简顶条 + 居中阅读区 + 安静底部输入框 -->
    <section class="flex min-w-0 flex-1 flex-col">
      <!-- 极简控制顶条：历史抽屉按钮、新对话、可折叠检索选项和右侧抽屉开关 -->
      <div
        class="border-b border-slate-200/70 bg-white/80 px-4 py-2 backdrop-blur dark:border-slate-800/80 dark:bg-[#111520]/80"
      >
        <div class="mx-auto flex max-w-3xl flex-wrap items-center justify-between gap-2">
          <!-- 左侧安静按钮组：历史会话、新建对话、展开高级检索选项 -->
          <div class="flex items-center gap-1.5">
            <!-- 切换左侧历史会话抽屉 -->
            <button
              type="button"
              class="btn-ghost !px-2 !py-1 text-xs"
              :title="drawerOpen ? '收起历史会话' : '展开历史会话'"
              data-testid="toggle-history-drawer"
              @click="drawerOpen = !drawerOpen"
            >
              <PanelLeftClose v-if="drawerOpen" class="h-4 w-4" />
              <PanelLeftOpen v-else class="h-4 w-4" />
              <span class="hidden sm:inline">历史</span>
            </button>

            <!-- 一键开启全新空白对话 -->
            <button
              type="button"
              class="btn-ghost !px-2 !py-1 text-xs"
              title="新建对话"
              @click="handleNewChat"
            >
              <Plus class="h-4 w-4" />
              <span class="hidden sm:inline">新对话</span>
            </button>

            <!-- 渐进式披露：一键展开/收起检索模式、TopK 和租户范围设置 -->
            <button
              type="button"
              class="btn-ghost !px-2.5 !py-1 text-xs"
              :class="optionsOpen ? 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300' : ''"
              data-testid="toggle-retrieval-options"
              @click="optionsOpen = !optionsOpen"
            >
              <SlidersHorizontal class="h-3.5 w-3.5" />
              <span>检索选项</span>
              <span class="font-mono text-[10px] opacity-70">{{ chat.retrievalMode }}</span>
            </button>
          </div>

          <!-- 右侧状态与抽屉按钮：运行状态、中断按钮和引用轨迹抽屉开关 -->
          <div class="flex items-center gap-2">
            <!-- 正在生成时显示当前 Agent 状态机阶段 -->
            <StatusBadge
              v-if="chat.streaming && chat.currentState"
              kind="agent"
              :value="chat.currentState"
              pulse
            />
            <!-- 正在生成时允许随时点“中断” -->
            <button
              v-if="chat.streaming"
              type="button"
              class="btn-danger !py-1 text-xs"
              data-testid="interrupt-btn"
              @click="handleInterrupt"
            >
              <Square class="h-3 w-3 fill-current" />
              中断
            </button>
            <!-- 展开或收起右侧引用来源与轨迹抽屉 -->
            <button
              type="button"
              class="btn-ghost !px-2.5 !py-1 text-xs"
              data-testid="toggle-citation-panel"
              @click="chat.rightPanelOpen = !chat.rightPanelOpen"
            >
              <PanelRightClose v-if="chat.rightPanelOpen" class="h-4 w-4" />
              <PanelRightOpen v-else class="h-4 w-4" />
              <span class="hidden sm:inline">引用与轨迹</span>
            </button>
          </div>
        </div>

        <!-- 可折叠的高级检索选项栏：平时静默隐藏，点“检索选项”立刻展开 -->
        <div
          v-show="optionsOpen"
          class="mx-auto mt-2.5 flex max-w-3xl flex-wrap items-center gap-3 border-t border-slate-200/70 pt-2.5 dark:border-slate-800/80"
          data-testid="retrieval-options-bar"
        >
          <!-- 三种检索模式切换条 -->
          <div class="flex items-center gap-1 rounded-xl bg-slate-100 p-0.5 dark:bg-slate-800/80">
            <button
              v-for="mode in retrievalModes"
              :key="mode"
              type="button"
              class="rounded-lg px-2.5 py-1 font-mono text-[11px] font-medium transition-colors"
              :class="
                chat.retrievalMode === mode
                  ? 'bg-white text-indigo-700 shadow-subtle dark:bg-[#171c28] dark:text-indigo-300'
                  : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              "
              @click="chat.retrievalMode = mode"
            >
              {{ mode }}
            </button>
          </div>

          <!-- 召回条数 TopK 下拉选择 -->
          <label class="flex items-center gap-1.5 text-xs text-slate-500">
            <span class="whitespace-nowrap">TopK</span>
            <select
              v-model.number="chat.topK"
              class="rounded-lg border border-slate-200 bg-white px-2 py-1 font-mono text-xs dark:border-slate-700 dark:bg-[#171c28]"
            >
              <option :value="3">3</option>
              <option :value="5">5</option>
              <option :value="8">8</option>
              <option :value="10">10</option>
            </select>
          </label>

          <!-- 仅全球管理员可见的企业租户检索范围选择器 -->
          <label
            v-if="auth.isGlobalAdmin"
            class="flex items-center gap-1.5 whitespace-nowrap text-xs text-violet-700 dark:text-violet-300"
          >
            <Globe class="h-3.5 w-3.5 shrink-0" />
            <span class="whitespace-nowrap">检索范围</span>
            <select
              v-model="chat.selectedWorkspaceId"
              class="max-w-[200px] rounded-lg border border-violet-200 bg-violet-50/60 px-2 py-1 text-xs font-medium text-violet-900 dark:border-violet-500/35 dark:bg-violet-950/35 dark:text-violet-200"
              data-testid="chat-workspace-scope"
            >
              <option value="">全部企业租户</option>
              <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                {{ ws.name }}
              </option>
            </select>
          </label>
        </div>
      </div>

      <!-- 中间居中阅读画布：充裕上下留白，一次只专注看对话 -->
      <div ref="messagesContainer" class="flex-1 overflow-y-auto px-4 py-8 sm:px-6">
        <!-- 加载中、空白欢迎引导页、消息流三态互斥展示 -->
        <div
          v-if="chat.messagesLoading"
          class="flex h-full items-center justify-center text-sm text-slate-400"
        >
          <Loader2 class="mr-2 h-4 w-4 animate-spin" />
          加载对话中...
        </div>
        <div
          v-else-if="chat.messages.length === 0"
          class="mx-auto flex h-full max-w-2xl flex-col items-center justify-center text-center"
        >
          <!-- 安静的单一靛蓝标识图标 -->
          <div
            class="flex h-11 w-11 items-center justify-center rounded-2xl bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
          >
            <Sparkles class="h-5 w-5" />
          </div>
          <!-- 简短平静的开场主标题 -->
          <h2 class="mt-4 text-xl font-semibold tracking-tight text-slate-900 dark:text-white">
            今天想查什么企业制度？
          </h2>
          <!-- 一句话核心说明，减少视觉负担 -->
          <p class="mt-2 max-w-md text-xs leading-relaxed text-slate-500 dark:text-slate-400">
            回答严格基于您有权限访问的企业文档并附原文引用，查不到时如实告知。
          </p>

          <!-- 精选安静开场建议卡（租户 3 条 / 全球管理员 4 条，柔和白底轻框） -->
          <div
            class="mt-7 grid w-full gap-2.5"
            :class="samplePrompts.length === 3 ? 'sm:grid-cols-1 max-w-lg' : 'sm:grid-cols-2'"
            data-testid="sample-prompt-chips"
          >
            <button
              v-for="sample in samplePrompts"
              :key="sample"
              type="button"
              class="card px-4 py-3 text-left text-xs leading-relaxed text-slate-700 transition-colors hover:border-indigo-300 hover:bg-indigo-50/30 dark:text-slate-200 dark:hover:border-indigo-500/40 dark:hover:bg-indigo-500/10"
              @click="handleSend(sample)"
            >
              {{ sample }}
            </button>
          </div>
        </div>
        <div v-else class="mx-auto max-w-3xl space-y-7">
          <!-- 逐条渲染用户问题和 AI 回答 -->
          <div
            v-for="msg in chat.messages"
            :key="msg.id"
            class="flex flex-col"
            :class="msg.role === 'USER' ? 'items-end' : 'items-start'"
          >
            <!-- 用户气泡使用简洁靛蓝圆角卡，AI 回答使用宽松阅读卡片 -->
            <div
              v-if="msg.role === 'USER'"
              class="max-w-[82%] rounded-2xl rounded-br-md bg-indigo-600 px-4 py-2.5 text-sm leading-relaxed text-white dark:bg-indigo-500"
            >
              {{ msg.content }}
            </div>
            <div v-else class="w-full space-y-3">
              <!-- AI 消息安静抬头：仅在生成中或非完成态显示状态胶囊 -->
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-xs font-semibold text-slate-700 dark:text-slate-300">
                  Knowledge Agent
                </span>
                <StatusBadge
                  v-if="msg.agentState && (msg.streaming || msg.agentState !== 'COMPLETED')"
                  kind="agent"
                  :value="msg.agentState"
                  :pulse="msg.streaming"
                />
              </div>

              <!-- 知识库依据不足时显示温和的防幻觉提醒条 -->
              <div
                v-if="msg.grounded === false && !msg.streaming"
                class="flex items-start gap-2.5 rounded-2xl border border-amber-200/80 bg-amber-50/60 px-4 py-3 text-xs text-amber-900 dark:border-amber-800/60 dark:bg-amber-950/25 dark:text-amber-200"
                data-testid="ungrounded-banner"
              >
                <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-amber-600 dark:text-amber-400" />
                <div>
                  <p class="font-semibold">知识库中未找到足够依据（已触发防幻觉拒答）</p>
                  <p class="mt-0.5 opacity-85">
                    当前权限范围内的文档没有覆盖该问题，请勿凭猜测执行制度。
                  </p>
                </div>
              </div>

              <!-- 发生错误时的清晰提示条 -->
              <div
                v-if="msg.error"
                class="rounded-2xl border border-rose-200/80 bg-rose-50/70 px-4 py-3 text-xs text-rose-700 dark:border-rose-900/60 dark:bg-rose-950/35 dark:text-rose-300"
              >
                {{ msg.error }}
              </div>

              <!-- Codex / Antigravity 风格实时思考与执行步骤时间线（生成时展开，完成后自动折叠） -->
              <ThinkingStepsCard
                v-if="msg.thinkingSteps?.length || msg.reasoningText"
                :steps="msg.thinkingSteps || []"
                :reasoning-text="msg.reasoningText"
                :streaming="msg.streaming"
                :total-latency-ms="msg.latencyMs"
              />

              <!-- AI 正文卡片：只在真正收到回答文字（或无思考步骤的兼容流）时渲染，避免重复转圈框 -->
              <div v-if="msg.content || (msg.streaming && !msg.thinkingSteps?.length)" class="card px-5 py-4">
                <!-- 兼容无细粒度步骤时的兜底等待提示，吐字后渲染 Markdown 与可点击角标 -->
                <div
                  v-if="msg.streaming && !msg.content"
                  class="flex items-center gap-2 text-xs text-slate-500"
                >
                  <Loader2 class="h-3.5 w-3.5 animate-spin text-indigo-500" />
                  <span>{{ chat.currentStepMessage || `正在处理：${msg.agentState || 'PLANNING'}...` }}</span>
                </div>
                <MarkdownRenderer
                  v-else
                  :content="msg.content"
                  @citation-click="(idx) => chat.focusCitation(idx, msg)"
                />
              </div>

              <!-- 任务被中断时展示断点恢复小条 -->
              <div
                v-if="msg.agentState === 'INTERRUPTED' && msg.agentRunId"
                class="flex items-center justify-between rounded-2xl border border-slate-200/80 bg-white px-4 py-2.5 text-xs dark:border-slate-800 dark:bg-[#131722]"
              >
                <span class="text-slate-500 dark:text-slate-400">
                  任务已在检查点安全暂停，可随时继续完成。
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
                  恢复执行
                </button>
              </div>

              <!-- 触发敏感动作审批门控时渲染交互式人工审批卡片 -->
              <ApprovalCard
                v-if="msg.pendingApproval"
                :approval="msg.pendingApproval"
                :can-approve="auth.isAdmin"
                :busy="approvalBusyId === msg.pendingApproval.id"
                @decide="handleApprovalDecision"
              />

              <!-- 消息底部安静的元信息与一键打开抽屉入口 -->
              <div class="flex flex-wrap items-center gap-3 px-1 text-[11px] text-slate-400 dark:text-slate-500">
                <!-- 点击展开右侧“引用来源”抽屉 -->
                <button
                  v-if="msg.citations?.length"
                  type="button"
                  class="inline-flex items-center gap-1 font-medium text-indigo-600 hover:underline dark:text-indigo-400"
                  @click="inspectTab(msg, 'citations')"
                >
                  <BookOpen class="h-3 w-3" />
                  {{ msg.citations.length }} 条引用来源
                </button>
                <!-- 点击展开右侧“Agent 轨迹”抽屉 -->
                <button
                  v-if="msg.agentRunId || msg.stepTraces?.length"
                  type="button"
                  class="inline-flex items-center gap-1 hover:text-indigo-600 dark:hover:text-indigo-400"
                  @click="inspectTab(msg, 'trace')"
                >
                  <GitBranch class="h-3 w-3" />
                  执行轨迹
                </button>
                <!-- 响应耗时 -->
                <span v-if="msg.latencyMs != null" class="font-mono">
                  {{ formatLatency(msg.latencyMs) }}
                </span>
                <!-- 消耗 Token 数 -->
                <span v-if="msg.usage?.totalTokens != null" class="font-mono">
                  {{ msg.usage.totalTokens }} tok
                </span>
                <!-- 估算费用 -->
                <span v-if="msg.usage?.estimatedCostUsd != null" class="font-mono">
                  {{ formatCostUsd(msg.usage.estimatedCostUsd) }}
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 底部安静居中提问输入框 -->
      <div class="border-t border-slate-200/70 bg-white/90 px-4 py-3.5 backdrop-blur dark:border-slate-800/80 dark:bg-[#111520]/90">
        <form class="mx-auto max-w-3xl" @submit.prevent="handleSend()">
          <div
            class="flex items-end gap-2 rounded-2xl border border-slate-200/90 bg-[#fafbfc] p-2 transition-all focus-within:border-indigo-400 focus-within:bg-white focus-within:ring-2 focus-within:ring-indigo-500/15 dark:border-slate-700/80 dark:bg-[#161b28] dark:focus-within:border-indigo-400 dark:focus-within:bg-[#171c28]"
          >
            <!-- 多行自适应提问输入框 -->
            <textarea
              v-model="promptInput"
              rows="2"
              class="max-h-40 min-h-[44px] flex-1 resize-none bg-transparent px-2.5 py-1.5 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none dark:text-slate-100"
              placeholder="输入企业制度问题、预算计算或通知请求…（Enter 发送，Shift+Enter 换行）"
              :disabled="chat.streaming"
              @keydown="handleKeydown"
            />
            <!-- 生成中显示停止按钮，平时显示发送按钮 -->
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

    <!-- 右侧“引用来源与 Agent 轨迹”抽屉：默认收起，点角标或按钮才平滑展开 -->
    <div
      v-if="chat.rightPanelOpen"
      class="fixed inset-y-14 right-0 z-30 w-full max-w-[380px] shrink-0 shadow-popover lg:static lg:inset-y-0 lg:w-[370px] lg:shadow-none"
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
