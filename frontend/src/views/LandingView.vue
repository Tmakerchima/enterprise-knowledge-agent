<script setup lang="ts">
// 引入 Vue 的挂载钩子和响应式变量
import { onMounted, ref } from 'vue'
// 引入产品首页使用的简洁线性图标
import {
  Sparkles,
  ArrowRight,
  ShieldCheck,
  SearchCheck,
  GitBranch,
  Lock,
  CheckCircle2,
  Sun,
  Moon
} from 'lucide-vue-next'
// 引入登录状态与健康探测仓库
import { useAuthStore } from '@/stores/auth'
// 引入浅色/深色主题切换仓库
import { useThemeStore } from '@/stores/theme'

// 拿到认证与健康检查仓库
const auth = useAuthStore()
// 拿到主题切换仓库
const theme = useThemeStore()

// 记录用户当前点击选中的架构流水线阶段（默认第 1 步）
const activeStage = ref(0)

// 4 步核心 RAG 与 Agent 架构流水线说明（点击任一卡片展开对应细节）
const pipelineStages = [
  {
    step: '01',
    title: '文档解析与分块',
    summary: '支持 PDF / DOCX / Markdown / TXT 异步解析、SHA-256 去重与页码章节保留。',
    metrics: ['PDFBox & POI', '重叠语义切片', '幂等上传']
  },
  {
    step: '02',
    title: '混合检索 + RRF',
    summary: '融合向量语义相似度与 BM25 关键词匹配，按租户与部门权限先过滤再排序。',
    metrics: ['pgvector + BM25', 'RRF 融合排序', '证据不足拒答']
  },
  {
    step: '03',
    title: '10 状态 Agent 引擎',
    summary: '显式状态机驱动与工具入参 JSON Schema 校验，完整记录轨迹、耗时与成本。',
    metrics: ['显式状态机', '工具参数校验', '中断与断点恢复']
  },
  {
    step: '04',
    title: '人工审批与引用溯源',
    summary: '敏感外部操作自动暂停等待管理员批准，正文附可点击的 [1][2] 原文角标。',
    metrics: ['内联引用角标', 'ADMIN 审批门控', '完整审计日志']
  }
]

// 4 张精炼的核心产品能力说明卡
const capabilities = [
  {
    icon: Lock,
    title: '严格多租户与 RBAC 隔离',
    desc: '不同企业数据独立隔离，检索时自动按全员 / 财务 / 管理员密级过滤，杜绝越权泄露。'
  },
  {
    icon: SearchCheck,
    title: 'Hybrid RAG 与防幻觉拒答',
    desc: '透明展示向量、关键词与 RRF 评分；知识库查不到依据时明确告知，绝不编造条款。'
  },
  {
    icon: GitBranch,
    title: '生产级 Agent 工程架构',
    desc: '显式状态机、超时重试、幂等键、SSE 实时流式推送与可回溯步骤轨迹。'
  },
  {
    icon: ShieldCheck,
    title: '高敏操作人工审批门控',
    desc: '发布全员公告等外部敏感动作自动进入待审批状态，经管理员审核后幂等执行。'
  }
]

// 打开首页时悄悄探一次后端健康状态，同时帮云端免费实例提前预热
onMounted(() => {
  void auth.fetchHealth()
})
</script>

<template>
  <!-- 宽裕留白、极简克制的企业产品着陆页 -->
  <div class="min-h-screen bg-[#fafbfc] text-slate-800 dark:bg-[#0d1017] dark:text-slate-100">
    <!-- 吸顶极简导航栏 -->
    <header
      class="sticky top-0 z-30 border-b border-slate-200/75 bg-white/85 backdrop-blur dark:border-slate-800/80 dark:bg-[#0d1017]/85"
    >
      <div class="mx-auto flex h-16 max-w-5xl items-center justify-between px-5">
        <!-- 品牌图标与名称 -->
        <div class="flex items-center gap-2.5">
          <div
            class="flex h-8 w-8 items-center justify-center rounded-xl bg-indigo-600 text-white dark:bg-indigo-500"
          >
            <Sparkles class="h-4 w-4" />
          </div>
          <span class="text-sm font-semibold tracking-tight text-slate-900 dark:text-white">
            Enterprise Knowledge Agent
          </span>
        </div>

        <!-- 右侧安静健康小点、主题切换和登录入口 -->
        <div class="flex items-center gap-2 sm:gap-3">
          <div
            v-if="auth.health"
            class="hidden items-center gap-1.5 rounded-full border border-slate-200/80 bg-[#fafbfc] px-2.5 py-1 font-mono text-[11px] text-slate-500 dark:border-slate-800 dark:bg-[#131722] dark:text-slate-400 md:flex"
          >
            <span class="h-1.5 w-1.5 rounded-full bg-emerald-500" />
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

          <!-- 已登录直接进工作台，未登录显示登录与注册按钮 -->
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
              创建工作区
              <ArrowRight class="h-4 w-4" />
            </RouterLink>
          </template>
        </div>
      </div>
    </header>

    <!-- 首屏主视觉：干净居中、大留白、单一行动焦点 -->
    <section class="mx-auto max-w-5xl px-5 pb-16 pt-20 sm:pt-28">
      <div class="mx-auto max-w-2xl text-center">
        <h1
          class="text-3xl font-bold tracking-tight text-slate-900 dark:text-white sm:text-5xl sm:leading-[1.15]"
        >
          可追溯、零幻觉的
          <span class="text-indigo-600 dark:text-indigo-400">企业知识库 AI Agent</span>
        </h1>

        <p class="mt-5 text-sm leading-7 text-slate-500 dark:text-slate-400 sm:text-base">
          将企业规章制度转化为精准可引用的智能问答平台，内置多租户权限隔离、pgvector 混合检索、10 状态 Agent 工作流与高敏操作人工审批。
        </p>

        <div class="mt-8 flex flex-wrap items-center justify-center gap-3">
          <RouterLink
            :to="auth.isAuthenticated ? '/chat' : '/auth'"
            class="btn-primary px-6 py-2.5 text-sm"
          >
            {{ auth.isAuthenticated ? '打开 AI 对话' : '体验演示工作区' }}
            <ArrowRight class="h-4 w-4" />
          </RouterLink>
          <RouterLink
            :to="auth.isAuthenticated ? '/knowledge' : '/auth?tab=register'"
            class="btn-secondary px-6 py-2.5 text-sm"
          >
            {{ auth.isAuthenticated ? '进入混合检索' : '创建企业空间' }}
          </RouterLink>
        </div>
      </div>

      <!-- 交互式 4 步流水线预览 -->
      <div class="mt-20">
        <div class="grid gap-3 md:grid-cols-4">
          <button
            v-for="(stage, idx) in pipelineStages"
            :key="stage.step"
            type="button"
            class="card p-4 text-left transition-colors"
            :class="
              activeStage === idx
                ? 'border-indigo-400 ring-2 ring-indigo-500/15 dark:border-indigo-400'
                : 'hover:border-slate-300 dark:hover:border-slate-700'
            "
            @click="activeStage = idx"
          >
            <span class="font-mono text-xs font-semibold text-indigo-600 dark:text-indigo-400">
              {{ stage.step }}
            </span>
            <p class="mt-2 text-sm font-semibold text-slate-900 dark:text-white">
              {{ stage.title }}
            </p>
            <p class="mt-1 line-clamp-2 text-xs leading-relaxed text-slate-500 dark:text-slate-400">
              {{ stage.summary }}
            </p>
          </button>
        </div>

        <!-- 当前选中阶段的安静详情条 -->
        <div class="card-muted mt-4 flex flex-col justify-between gap-4 p-5 sm:flex-row sm:items-center">
          <div class="max-w-xl">
            <p class="text-sm font-semibold text-slate-900 dark:text-white">
              {{ pipelineStages[activeStage].step }} · {{ pipelineStages[activeStage].title }}
            </p>
            <p class="mt-1 text-xs leading-relaxed text-slate-500 dark:text-slate-400">
              {{ pipelineStages[activeStage].summary }}
            </p>
          </div>
          <div class="flex flex-wrap gap-2">
            <span
              v-for="m in pipelineStages[activeStage].metrics"
              :key="m"
              class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200/80 bg-white px-2.5 py-1 text-xs text-slate-700 dark:border-slate-700 dark:bg-[#171c28] dark:text-slate-200"
            >
              <CheckCircle2 class="h-3.5 w-3.5 text-indigo-500" />
              {{ m }}
            </span>
          </div>
        </div>
      </div>
    </section>

    <!-- 核心工程特性四格卡片 -->
    <section class="mx-auto max-w-5xl border-t border-slate-200/70 px-5 py-16 dark:border-slate-800/80">
      <div class="grid gap-4 sm:grid-cols-2">
        <div v-for="cap in capabilities" :key="cap.title" class="card p-6">
          <component :is="cap.icon" class="h-5 w-5 text-indigo-600 dark:text-indigo-400" />
          <h3 class="mt-3.5 text-sm font-semibold text-slate-900 dark:text-white">
            {{ cap.title }}
          </h3>
          <p class="mt-1.5 text-xs leading-6 text-slate-500 dark:text-slate-400">
            {{ cap.desc }}
          </p>
        </div>
      </div>
    </section>
  </div>
</template>
