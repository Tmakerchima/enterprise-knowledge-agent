<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  Sparkles,
  ArrowRight,
  ShieldCheck,
  SearchCheck,
  GitBranch,
  FileText,
  Lock,
  CheckCircle2,
  Sun,
  Moon,
  Activity,
  Cpu
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'

const auth = useAuthStore()
const theme = useThemeStore()

const activeStage = ref(0)

const pipelineStages = [
  {
    step: '01',
    title: '文档解析与语义分块',
    badge: 'Ingestion',
    summary: '支持 PDF / DOCX / Markdown / TXT 异步解析、SHA-256 去重与页码/章节元数据保留。',
    metrics: ['Apache PDFBox & POI', '重叠语义切片', '幂等上传与失败重试']
  },
  {
    step: '02',
    title: '混合检索 + RRF 融合排序',
    badge: 'Hybrid RAG',
    summary: '结合 Vector 向量相似度与 Keyword 词法匹配，执行 Reciprocal Rank Fusion 融合重排。',
    metrics: ['Vector + Keyword + RRF', '租户与部门 RBAC 检索过滤', '低置信度自动拒答']
  },
  {
    step: '03',
    title: '显式状态机 Agent 编排',
    badge: 'Agent Runtime',
    summary: '确定性状态流转与 JSON Schema 工具校验，全程记录步骤轨迹、耗时与 Token 成本。',
    metrics: ['PLANNING → RETRIEVING → SYNTHESIZING', '工具入参前置校验', '支持实时中断与检查点恢复']
  },
  {
    step: '04',
    title: '人工审批门控与可信引用',
    badge: 'Governance',
    summary: '高风险外部动作自动暂停进入 AWAITING_APPROVAL，经管理员审批后幂等执行，回答附可点击原文引用。',
    metrics: ['内联引用角标 [1][2]', 'ADMIN 敏感动作审批门控', '完整审计与检索日志']
  }
]

const capabilities = [
  {
    icon: Lock,
    title: '严格多租户与 RBAC 权限隔离',
    desc: '每个工作区独立隔离，检索时自动校验 ALL_EMPLOYEES / FINANCE / ADMIN_ONLY 文档密级，杜绝越权泄露。'
  },
  {
    icon: SearchCheck,
    title: '可验证的 Hybrid RAG 与防幻觉保护',
    desc: '混合检索并输出向量/关键词/RRF 透明评分，证据不足时显式声明无法确认，绝不编造政策数字。'
  },
  {
    icon: GitBranch,
    title: '生产级 Agent 工程架构',
    desc: '内置显式状态机、超时重试、幂等键、实时 SSE 流式推送、任务中断/恢复与全链路 Trace 可观测性。'
  },
  {
    icon: ShieldCheck,
    title: '高敏操作 Human-in-the-Loop',
    desc: '诸如发布全员政策公告等外部副作用工具，强制进入人工审批状态，管理员一键批准或拒绝并留痕。'
  }
]

onMounted(() => {
  void auth.fetchHealth()
})
</script>

<template>
  <div class="min-h-screen bg-white text-slate-900 dark:bg-[#0b0d12] dark:text-slate-100">
    <!-- Top Nav -->
    <header
      class="sticky top-0 z-30 border-b border-slate-200/80 bg-white/85 backdrop-blur dark:border-slate-800/80 dark:bg-[#0b0d12]/85"
    >
      <div class="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
        <div class="flex items-center gap-2.5">
          <div
            class="flex h-8 w-8 items-center justify-center rounded-lg bg-gradient-to-br from-indigo-600 to-violet-600 text-white shadow-subtle"
          >
            <Sparkles class="h-4 w-4" />
          </div>
          <span class="text-sm font-semibold tracking-tight">Enterprise Knowledge Agent</span>
        </div>

        <div class="flex items-center gap-2 sm:gap-3">
          <div
            v-if="auth.health"
            class="hidden items-center gap-1.5 rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 font-mono text-[11px] text-slate-600 dark:border-slate-800 dark:bg-[#141822] dark:text-slate-300 md:flex"
          >
            <span class="h-2 w-2 rounded-full bg-emerald-500" />
            <span>API UP · {{ auth.health.aiConfigured && auth.health.chatModel ? auth.health.chatModel : auth.health.aiProvider }}</span>
          </div>

          <button
            type="button"
            class="btn-ghost !p-2"
            :title="theme.mode === 'dark' ? '切换浅色主题' : '切换深色主题'"
            @click="theme.toggle()"
          >
            <Sun v-if="theme.mode === 'dark'" class="h-4 w-4 text-amber-400" />
            <Moon v-else class="h-4 w-4" />
          </button>

          <RouterLink
            v-if="auth.isAuthenticated"
            to="/dashboard"
            class="btn-primary text-xs sm:text-sm"
          >
            进入工作台
            <ArrowRight class="h-4 w-4" />
          </RouterLink>
          <template v-else>
            <RouterLink to="/auth" class="btn-ghost text-xs sm:text-sm">登录</RouterLink>
            <RouterLink to="/auth?tab=register" class="btn-primary text-xs sm:text-sm">
              免费创建工作区
              <ArrowRight class="h-4 w-4" />
            </RouterLink>
          </template>
        </div>
      </div>
    </header>

    <!-- Hero -->
    <section class="relative overflow-hidden border-b border-slate-200/80 dark:border-slate-800/80">
      <div
        class="pointer-events-none absolute inset-0 bg-[radial-gradient(ellipse_at_top,_var(--tw-gradient-stops))] from-indigo-500/10 via-transparent to-transparent dark:from-indigo-500/15"
      />
      <div class="relative mx-auto max-w-6xl px-4 pb-20 pt-16 sm:px-6 sm:pt-24">
        <div class="mx-auto max-w-3xl text-center">
          <div
            class="inline-flex items-center gap-2 rounded-full border border-indigo-200/80 bg-indigo-50/80 px-3 py-1 text-xs font-medium text-indigo-700 dark:border-indigo-500/30 dark:bg-indigo-500/10 dark:text-indigo-300"
          >
            <Activity class="h-3.5 w-3.5" />
            <span>Hybrid RAG · Multi-Tenant RBAC · State-Machine Agent</span>
          </div>

          <h1
            class="mt-6 text-4xl font-bold tracking-tight text-slate-900 dark:text-white sm:text-5xl sm:leading-[1.12]"
          >
            让企业内部文档成为
            <span class="bg-gradient-to-r from-indigo-600 to-violet-600 bg-clip-text text-transparent dark:from-indigo-400 dark:to-violet-400">
              可追溯、零幻觉的 AI 智库
            </span>
          </h1>

          <p class="mt-5 text-base leading-relaxed text-slate-600 dark:text-slate-400 sm:text-lg">
            专为中小企业打造的生产级企业知识库 AI Agent。整合员工手册、差旅报销、财务规范、产品售后与合同制度，提供精准原文引用、部门权限隔离、确定性工具执行与敏感操作人工审批。
          </p>

          <div class="mt-8 flex flex-wrap items-center justify-center gap-3">
            <RouterLink
              :to="auth.isAuthenticated ? '/chat' : '/auth'"
              class="btn-primary px-5 py-2.5 text-sm"
            >
              {{ auth.isAuthenticated ? '打开 AI 知识对话' : '立即体验演示工作区' }}
              <ArrowRight class="h-4 w-4" />
            </RouterLink>
            <RouterLink
              :to="auth.isAuthenticated ? '/knowledge' : '/auth?tab=register'"
              class="btn-secondary px-5 py-2.5 text-sm"
            >
              {{ auth.isAuthenticated ? '进入混合检索实验室' : '创建企业工作区' }}
            </RouterLink>
          </div>
        </div>

        <!-- Interactive Pipeline Preview -->
        <div class="mt-16">
          <div class="mb-4 flex items-center justify-between">
            <p class="text-xs font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
              Production RAG & Agent Pipeline Architecture
            </p>
            <span class="font-mono text-xs text-slate-400">点击阶段查看工程细节</span>
          </div>

          <div class="grid gap-3 md:grid-cols-4">
            <button
              v-for="(stage, idx) in pipelineStages"
              :key="stage.step"
              type="button"
              class="card p-4 text-left transition-all"
              :class="
                activeStage === idx
                  ? 'border-indigo-500 ring-2 ring-indigo-500/20 dark:border-indigo-400'
                  : 'hover:border-slate-300 dark:hover:border-slate-700'
              "
              @click="activeStage = idx"
            >
              <div class="flex items-center justify-between">
                <span class="font-mono text-xs font-semibold text-indigo-600 dark:text-indigo-400">
                  {{ stage.step }}
                </span>
                <span
                  class="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                >
                  {{ stage.badge }}
                </span>
              </div>
              <p class="mt-2.5 text-sm font-semibold text-slate-900 dark:text-white">
                {{ stage.title }}
              </p>
              <p class="mt-1.5 line-clamp-2 text-xs leading-relaxed text-slate-500 dark:text-slate-400">
                {{ stage.summary }}
              </p>
            </button>
          </div>

          <!-- Active Stage Detail Panel -->
          <div class="card-muted mt-4 flex flex-col justify-between gap-4 p-5 sm:flex-row sm:items-center">
            <div class="max-w-2xl">
              <div class="flex items-center gap-2">
                <Cpu class="h-4 w-4 text-indigo-600 dark:text-indigo-400" />
                <span class="text-sm font-semibold text-slate-900 dark:text-white">
                  阶段 {{ pipelineStages[activeStage].step }}：{{ pipelineStages[activeStage].title }}
                </span>
              </div>
              <p class="mt-1.5 text-xs leading-relaxed text-slate-600 dark:text-slate-300">
                {{ pipelineStages[activeStage].summary }}
              </p>
            </div>
            <div class="flex flex-wrap gap-2">
              <span
                v-for="m in pipelineStages[activeStage].metrics"
                :key="m"
                class="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 dark:border-slate-700 dark:bg-[#161a24] dark:text-slate-200"
              >
                <CheckCircle2 class="h-3.5 w-3.5 text-emerald-500" />
                {{ m }}
              </span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- Core Capabilities -->
    <section class="mx-auto max-w-6xl px-4 py-16 sm:px-6">
      <div class="max-w-2xl">
        <h2 class="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
          从制度文档到可审计 AI 决策的一体化平台
        </h2>
        <p class="mt-2 text-sm text-slate-600 dark:text-slate-400">
          每个交互按钮、检索面板与审批流均直连后端真实 REST / SSE 服务，提供开箱即用的生产级体验。
        </p>
      </div>

      <div class="mt-8 grid gap-4 sm:grid-cols-2">
        <div v-for="cap in capabilities" :key="cap.title" class="card p-5">
          <div
            class="flex h-9 w-9 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-400"
          >
            <component :is="cap.icon" class="h-5 w-5" />
          </div>
          <h3 class="mt-3.5 text-base font-semibold text-slate-900 dark:text-white">
            {{ cap.title }}
          </h3>
          <p class="mt-1.5 text-sm leading-relaxed text-slate-600 dark:text-slate-400">
            {{ cap.desc }}
          </p>
        </div>
      </div>

      <!-- Bottom CTA -->
      <div
        class="mt-12 flex flex-col items-start justify-between gap-4 rounded-2xl border border-indigo-200/80 bg-gradient-to-r from-indigo-50 to-slate-50 p-6 dark:border-indigo-500/20 dark:from-indigo-950/30 dark:to-[#11141c] sm:flex-row sm:items-center sm:p-8"
      >
        <div>
          <h3 class="text-lg font-semibold text-slate-900 dark:text-white">
            准备好构建你的企业知识库 Agent 了吗？
          </h3>
          <p class="mt-1 text-sm text-slate-600 dark:text-slate-400">
            上传 PDF / DOCX / Markdown 规章制度，几秒内开启带引用与权限隔离的 AI 知识问答。
          </p>
        </div>
        <RouterLink
          :to="auth.isAuthenticated ? '/dashboard' : '/auth'"
          class="btn-primary shrink-0 px-5 py-2.5"
        >
          <FileText class="h-4 w-4" />
          {{ auth.isAuthenticated ? '前往工作台' : '登录或注册' }}
        </RouterLink>
      </div>
    </section>
  </div>
</template>
