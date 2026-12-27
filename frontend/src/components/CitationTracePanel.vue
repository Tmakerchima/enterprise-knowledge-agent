<script setup lang="ts">
// 引入 Vue 的响应式变量和监听器
import { ref, watch } from 'vue'
// 引入书本、轨迹分支、文档、展开折叠箭头、时钟、硬币、芯片和关闭图标
import {
  BookOpen,
  GitBranch,
  FileText,
  ChevronDown,
  ChevronUp,
  Clock,
  Coins,
  Cpu,
  X
} from 'lucide-vue-next'
// 引入统一状态徽章组件
import StatusBadge from './StatusBadge.vue'
// 引入 Agent 状态、步骤轨迹和引用来源类型
import type { AgentRunState, AgentStepTrace, Citation } from '@/types/api'
// 引入花费、耗时和评分格式化工具
import { formatCostUsd, formatLatency, formatScore } from '@/utils/format'
// 引入从文档信息推断企业来源的小工具
import { extractCompanyName } from '@/utils/corpusMeta'

// 声明父组件传入的参数：当前页签、引用列表、轨迹步骤、选中的引用序号、运行指标
const props = defineProps<{
  tab: 'citations' | 'trace'
  citations: Citation[]
  steps: AgentStepTrace[]
  selectedCitationIndex: number | null
  runMeta: {
    runId?: string | null
    latencyMs?: number | null
    totalTokens?: number | null
    estimatedCostUsd?: number | null
    state?: AgentRunState | null
  }
}>()

// 声明向父组件回报的事件：切换页签或关闭抽屉
const emit = defineEmits<{
  (e: 'update:tab', value: 'citations' | 'trace'): void
  (e: 'close'): void
}>()

// 记录每一条引用卡片当前是否展开显示完整原文
const expandedMap = ref<Record<number, boolean>>({})

// 当用户在正文点击某个 [1] 角标时，自动展开对应的那一条引用卡片
watch(
  () => props.selectedCitationIndex,
  (idx) => {
    // 只要选中了有效序号就立刻展开它
    if (idx != null) {
      expandedMap.value[idx] = true
    }
  }
)

// 点击引用卡片时在“收起预览”和“展开全文”之间切换
function toggleExpand(index: number) {
  expandedMap.value[index] = !expandedMap.value[index]
}

// 把步骤记录里的 JSON 输入输出整理成带缩进的易读文本
function formatJson(raw?: string | null): string {
  // 空字符串直接返回空
  if (!raw) return ''
  try {
    // 解析 JSON 并按 2 空格缩进美化
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    // 非标准 JSON 就原样显示
    return raw
  }
}
</script>

<template>
  <!-- 右侧可收起的“引用来源与 Agent 轨迹”安静抽屉 -->
  <aside
    class="flex h-full w-full flex-col border-l border-slate-200/80 bg-[#fafbfc] dark:border-slate-800/80 dark:bg-[#0e121b]"
  >
    <!-- 顶部页签切换条和关闭按钮 -->
    <div
      class="flex items-center justify-between border-b border-slate-200/75 px-3.5 py-3 dark:border-slate-800/80"
    >
      <!-- 在“引用来源”和“Agent 轨迹”两个视角之间切换 -->
      <div class="flex items-center gap-1 rounded-xl bg-slate-200/60 p-1 dark:bg-slate-800/80">
        <!-- 引用来源页签按钮 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs font-medium transition-colors"
          :class="
            tab === 'citations'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
          "
          @click="emit('update:tab', 'citations')"
        >
          <BookOpen class="h-3.5 w-3.5" />
          引用来源
          <!-- 当前命中的引用条数 -->
          <span
            class="rounded-full bg-indigo-50 px-1.5 font-mono text-[10px] text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
          >
            {{ citations.length }}
          </span>
        </button>
        <!-- Agent 轨迹页签按钮 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs font-medium transition-colors"
          :class="
            tab === 'trace'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
          "
          @click="emit('update:tab', 'trace')"
        >
          <GitBranch class="h-3.5 w-3.5" />
          Agent Trace
          <!-- 执行经过的状态机步数 -->
          <span
            class="rounded-full bg-slate-200/80 px-1.5 font-mono text-[10px] text-slate-600 dark:bg-slate-700 dark:text-slate-300"
          >
            {{ steps.length }}
          </span>
        </button>
      </div>

      <!-- 关闭右侧抽屉，回到专注对话画布 -->
      <button
        type="button"
        class="btn-ghost !p-1.5"
        title="收起抽屉"
        @click="emit('close')"
      >
        <X class="h-4 w-4" />
      </button>
    </div>

    <!-- 根据当前激活页签分别展示“引用来源列表”或“Agent 执行时间线” -->
    <div v-if="tab === 'citations'" class="flex-1 space-y-3 overflow-y-auto p-3.5">
      <!-- 没有引用时给出安静温和的空状态说明 -->
      <div
        v-if="citations.length === 0"
        class="flex flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 px-4 py-12 text-center dark:border-slate-800"
      >
        <BookOpen class="h-6 w-6 text-slate-300 dark:text-slate-600" />
        <p class="mt-2.5 text-xs font-medium text-slate-600 dark:text-slate-400">暂无引用来源</p>
        <p class="mt-1 text-[11px] text-slate-400 dark:text-slate-500">
          提问后命中的原文片段与匹配度将在这里展示。
        </p>
      </div>

      <!-- 逐条展示每一份被引用的企业原文切片 -->
      <div
        v-for="cit in citations"
        :key="`${cit.index}-${cit.chunkId || cit.fileName}`"
        class="card cursor-pointer p-3.5 transition-all"
        :class="
          selectedCitationIndex === cit.index
            ? 'ring-2 ring-indigo-500/60 dark:ring-indigo-400/60'
            : 'hover:border-slate-300 dark:hover:border-slate-700'
        "
        data-testid="citation-item"
        @click="toggleExpand(cit.index)"
      >
        <!-- 引用卡片头部：角标序号、文档标题、文件名与展开箭头 -->
        <div class="flex items-start justify-between gap-2">
          <div class="flex min-w-0 items-center gap-2.5">
            <!-- 醒目小序号，与正文 [1] 一一对应 -->
            <span
              class="inline-flex h-5 min-w-[22px] shrink-0 items-center justify-center rounded-md bg-indigo-600 px-1 font-mono text-[11px] font-semibold text-white dark:bg-indigo-500"
            >
              {{ cit.index }}
            </span>
            <!-- 文档名称和原始文件位置 -->
            <div class="min-w-0">
              <p class="truncate text-xs font-semibold text-slate-900 dark:text-slate-100">
                {{ cit.documentTitle || cit.fileName }}
              </p>
              <p class="flex items-center gap-1 truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">
                <FileText class="h-3 w-3 shrink-0" />
                <span class="truncate">{{ cit.fileName }}</span>
                <span v-if="cit.pageNumber != null">· P{{ cit.pageNumber }}</span>
              </p>
            </div>
          </div>

          <!-- 展开/收起指示箭头 -->
          <button type="button" class="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200">
            <ChevronUp v-if="expandedMap[cit.index]" class="h-4 w-4" />
            <ChevronDown v-else class="h-4 w-4" />
          </button>
        </div>

        <!-- 所属企业、章节标题、相关度分数与密级小标签 -->
        <div class="mt-2.5 flex flex-wrap items-center gap-1.5">
          <!-- 企业租户出处标签 -->
          <span
            class="rounded-md bg-indigo-50 px-1.5 py-0.5 text-[10px] font-semibold text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300"
            data-testid="citation-workspace-badge"
          >
            {{ cit.workspaceName || extractCompanyName({ title: cit.documentTitle, fileName: cit.fileName }) }}
          </span>
          <!-- 所属章节名 -->
          <span
            v-if="cit.sectionTitle"
            class="rounded-md bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600 dark:bg-slate-800 dark:text-slate-300"
          >
            {{ cit.sectionTitle }}
          </span>
          <!-- 检索相似度分数 -->
          <span
            v-if="cit.score != null"
            class="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-[11px] text-slate-600 dark:bg-slate-800 dark:text-slate-300"
          >
            {{ formatScore(cit.score) }}
          </span>
          <!-- 文档访问密级 -->
          <StatusBadge v-if="cit.accessLevel" kind="access" :value="cit.accessLevel" />
        </div>

        <!-- 原文摘录：默认折叠为 3 行，点击卡片展开完整段落 -->
        <p
          class="mt-2.5 rounded-xl bg-slate-50/90 p-2.5 text-xs leading-relaxed text-slate-700 dark:bg-[#0d1017] dark:text-slate-300"
          :class="expandedMap[cit.index] ? 'whitespace-pre-wrap' : 'line-clamp-3'"
        >
          {{ cit.snippet }}
        </p>
      </div>
    </div>
    <div v-else class="flex-1 space-y-3 overflow-y-auto p-3.5">
      <!-- 如果有运行 ID，在顶部展示耗时、Token 用量和费用概览 -->
      <div v-if="runMeta.runId" class="card p-3.5">
        <div class="flex items-center justify-between gap-2">
          <!-- 运行短编号 -->
          <span class="font-mono text-[11px] text-slate-500 dark:text-slate-400">
            Run {{ runMeta.runId.slice(0, 8) }}
          </span>
          <!-- 最终状态机状态 -->
          <StatusBadge v-if="runMeta.state" kind="agent" :value="runMeta.state" />
        </div>
        <!-- 3 项核心运行指标 -->
        <div class="mt-3 grid grid-cols-3 gap-2 text-center">
          <!-- 总耗时 -->
          <div class="rounded-xl bg-slate-50 p-2 dark:bg-[#0d1017]">
            <Clock class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ formatLatency(runMeta.latencyMs) }}
            </p>
            <p class="text-[10px] text-slate-500">耗时</p>
          </div>
          <!-- 总 Token 数量 -->
          <div class="rounded-xl bg-slate-50 p-2 dark:bg-[#0d1017]">
            <Cpu class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ runMeta.totalTokens ?? '—' }}
            </p>
            <p class="text-[10px] text-slate-500">Tokens</p>
          </div>
          <!-- 预估美元花费 -->
          <div class="rounded-xl bg-slate-50 p-2 dark:bg-[#0d1017]">
            <Coins class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ formatCostUsd(runMeta.estimatedCostUsd) }}
            </p>
            <p class="text-[10px] text-slate-500">估算成本</p>
          </div>
        </div>
      </div>

      <!-- 没有步骤时显示安静提示，有步骤时渲染竖向时间轴 -->
      <div
        v-if="steps.length === 0"
        class="flex flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 px-4 py-12 text-center dark:border-slate-800"
      >
        <GitBranch class="h-6 w-6 text-slate-300 dark:text-slate-600" />
        <p class="mt-2.5 text-xs font-medium text-slate-600 dark:text-slate-400">暂无执行轨迹</p>
        <p class="mt-1 text-[11px] text-slate-400 dark:text-slate-500">
          Agent 的每一步状态切换与工具调用都会记录在这里。
        </p>
      </div>
      <ol v-else class="relative ml-2 space-y-3 border-l border-slate-200 pl-4 dark:border-slate-800">
        <!-- 逐个绘制状态机流转节点 -->
        <li
          v-for="(step, idx) in steps"
          :key="step.id || idx"
          class="relative"
        >
          <!-- 时间轴上的彩色小圆点：失败红、完成绿、进行靛蓝 -->
          <span
            class="absolute -left-[21px] top-2 h-2.5 w-2.5 rounded-full border-2 border-[#fafbfc] dark:border-[#0e121b]"
            :class="
              step.errorMessage
                ? 'bg-rose-500'
                : step.toState === 'COMPLETED'
                  ? 'bg-emerald-500'
                  : 'bg-indigo-500'
            "
          />
          <!-- 单步执行详情卡片 -->
          <div class="card p-3">
            <!-- 状态跳转箭头和单步耗时 -->
            <div class="flex flex-wrap items-center justify-between gap-1.5">
              <span class="font-mono text-[11px] font-semibold text-slate-800 dark:text-slate-200">
                <template v-if="step.fromState && step.toState">
                  {{ step.fromState }} → {{ step.toState }}
                </template>
                <template v-else>
                  {{ step.stepName || `Step ${step.stepOrder ?? idx + 1}` }}
                </template>
              </span>
              <span
                v-if="step.latencyMs != null"
                class="font-mono text-[10px] text-slate-500 dark:text-slate-400"
              >
                {{ formatLatency(step.latencyMs) }}
              </span>
            </div>

            <!-- 步骤名称和状态 -->
            <p v-if="step.stepName" class="mt-1 font-mono text-[11px] text-slate-500 dark:text-slate-400">
              {{ step.stepName }}
              <span v-if="step.status" class="ml-1 opacity-75">({{ step.status }})</span>
            </p>

            <!-- 如果这一步调用了工具，展示工具徽章 -->
            <div v-if="step.toolName" class="mt-1.5">
              <span
                class="inline-flex items-center rounded-md bg-indigo-50 px-1.5 py-0.5 font-mono text-[11px] font-medium text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300"
              >
                tool: {{ step.toolName }}
              </span>
            </div>

            <!-- 工具输入参数 JSON 预览 -->
            <pre
              v-if="step.inputJson && step.inputJson !== '{}'"
              class="mt-2 max-h-28 overflow-auto rounded-lg bg-slate-900 p-2 font-mono text-[11px] text-slate-100 dark:bg-[#090c12]"
            >{{ formatJson(step.inputJson) }}</pre>

            <!-- 工具输出结果 JSON 预览 -->
            <pre
              v-if="step.outputJson && step.outputJson !== '{}'"
              class="mt-1.5 max-h-28 overflow-auto rounded-lg bg-slate-50 p-2 font-mono text-[11px] text-slate-600 dark:bg-[#0d1017] dark:text-slate-400"
            >{{ formatJson(step.outputJson) }}</pre>

            <!-- 如果这一步出错，温和标出失败原因 -->
            <p
              v-if="step.errorMessage"
              class="mt-1.5 rounded-lg bg-rose-50 p-2 text-[11px] text-rose-700 dark:bg-rose-950/40 dark:text-rose-300"
            >
              {{ step.errorMessage }}
            </p>
          </div>
        </li>
      </ol>
    </div>
  </aside>
</template>
