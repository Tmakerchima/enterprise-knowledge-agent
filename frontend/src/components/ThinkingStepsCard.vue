<script setup lang="ts">
// 引入 Vue 的计算属性、响应式变量和监听器
import { computed, ref, watch } from 'vue'
// 引入对勾、转圈、警告、折叠箭头和思考小图标
import {
  CheckCircle2,
  Loader2,
  AlertCircle,
  ChevronRight,
  ChevronDown,
  Sparkles
} from 'lucide-vue-next'
// 引入单条思考步骤的数据类型
import type { ThinkingStep } from '@/types/api'
// 引入毫秒耗时格式化小工具
import { formatLatency } from '@/utils/format'

// 接收父组件传入的思考步骤列表、模型推理草稿、是否在生成中、以及整次问答总耗时
const props = defineProps<{
  steps: ThinkingStep[]
  reasoningText?: string
  streaming?: boolean
  totalLatencyMs?: number | null
}>()

// ADHD 友好智能折叠：流式生成时默认展开方便实时盯进度，答完后自动折叠成安静一行
const expanded = ref(Boolean(props.streaming))
// 模型深度思考草稿默认也支持独立展开或收起，避免文字墙干扰
const reasoningExpanded = ref(false)

// 监听生成状态变化：开始流式回答时展开，生成一结束立刻安静折叠
watch(
  () => props.streaming,
  (isStreaming) => {
    expanded.value = Boolean(isStreaming)
  }
)

// 统计已经跑完的步骤数量
const doneCount = computed(() => props.steps.filter((s) => s.status === 'done').length)
// 找出当前正在转圈执行的那一步（用于折叠态标题摘要）
const runningStep = computed(() => props.steps.find((s) => s.status === 'running'))
// 判断是否包含失败步骤
const hasFailedStep = computed(() => props.steps.some((s) => s.status === 'failed'))

// 计算时间线总耗时：优先用后端返回的整轮耗时，否则累加各步耗时
const summaryLatency = computed(() => {
  // 有总耗时就直接格式化展示
  if (props.totalLatencyMs != null) {
    return formatLatency(props.totalLatencyMs)
  }
  // 否则把每一步记下来的毫秒数加起来
  const sum = props.steps.reduce((acc, s) => acc + (s.durationMs || 0), 0)
  // 大于 0 才展示耗时，避免显示 0 ms
  return sum > 0 ? formatLatency(sum) : ''
})

// 组合单行折叠胶囊上的精炼标题文字（例如：思考过程 · 已完成 4 步 · 6.5 s）
const headerSummary = computed(() => {
  // 正在执行中时，直接报出此刻正在干的那一步
  if (props.streaming && runningStep.value) {
    return `思考过程 · ${runningStep.value.title}…`
  }
  // 如果某一步失败了，给出清晰温和的提示
  if (hasFailedStep.value) {
    return `思考过程 · 执行中断（已完成 ${doneCount.value}/${props.steps.length} 步）`
  }
  // 正常完成后展示简洁单行总结
  const stepText = `已完成 ${props.steps.length} 步`
  return summaryLatency.value
    ? `思考过程 · ${stepText} · ${summaryLatency.value}`
    : `思考过程 · ${stepText}`
})
</script>

<template>
  <!-- Codex / Antigravity 风格极简思考步骤卡：安静低噪，支持一键展开或收起 -->
  <div
    class="rounded-2xl border border-slate-200/75 bg-white/85 dark:border-slate-800/80 dark:bg-[#131722]/90"
    data-testid="thinking-steps-card"
  >
    <!-- 顶部可点击单行摘要栏 -->
    <button
      type="button"
      class="flex w-full items-center justify-between gap-2 px-3.5 py-2.5 text-left text-xs transition-colors hover:bg-slate-50/80 dark:hover:bg-slate-800/40"
      :class="expanded ? 'rounded-t-2xl' : 'rounded-2xl'"
      :aria-expanded="expanded"
      data-testid="thinking-steps-toggle"
      @click="expanded = !expanded"
    >
      <span class="flex min-w-0 items-center gap-2">
        <!-- 展开/收起小箭头 -->
        <ChevronDown v-if="expanded" class="h-3.5 w-3.5 shrink-0 text-slate-400" />
        <ChevronRight v-else class="h-3.5 w-3.5 shrink-0 text-slate-400" />

        <!-- 进行中显示平静靛蓝转圈，失败显示浅红警示，完成显示柔和星标 -->
        <Loader2 v-if="streaming" class="h-3.5 w-3.5 shrink-0 animate-spin text-indigo-500" />
        <AlertCircle v-else-if="hasFailedStep" class="h-3.5 w-3.5 shrink-0 text-rose-500" />
        <Sparkles v-else class="h-3.5 w-3.5 shrink-0 text-indigo-500/80 dark:text-indigo-400" />

        <!-- 单行摘要文字 -->
        <span class="truncate font-medium text-slate-700 dark:text-slate-200">
          {{ headerSummary }}
        </span>
      </span>

      <!-- 右侧安静的步骤计数小标 -->
      <span class="shrink-0 font-mono text-[10px] text-slate-400">
        {{ expanded ? '收起' : '展开' }}
      </span>
    </button>

    <!-- 展开后的极简竖向时间线 + 可选模型推理过程 -->
    <div
      v-if="expanded"
      class="border-t border-slate-200/70 px-4 py-3 dark:border-slate-800/80"
      data-testid="thinking-steps-body"
    >
      <!-- 竖向浅灰引导线串联每一步思考与工具执行 -->
      <ol class="relative ml-2 space-y-2.5 border-l border-slate-200/85 pl-4 dark:border-slate-800">
        <li
          v-for="step in steps"
          :key="step.id"
          class="relative"
          data-testid="thinking-step-item"
        >
          <!-- 左侧状态小图标稳稳卡在时间线上 -->
          <span
            class="absolute -left-[25px] top-0.5 flex h-4 w-4 items-center justify-center rounded-full bg-white dark:bg-[#131722]"
          >
            <Loader2 v-if="step.status === 'running'" class="h-3.5 w-3.5 animate-spin text-indigo-500" />
            <AlertCircle v-else-if="step.status === 'failed'" class="h-3.5 w-3.5 text-rose-500" />
            <CheckCircle2 v-else class="h-3.5 w-3.5 text-emerald-500 dark:text-emerald-400" />
          </span>

          <!-- 单步标题、工具小标与耗时 -->
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex flex-wrap items-center gap-1.5">
              <span
                class="text-xs font-medium"
                :class="
                  step.status === 'running'
                    ? 'text-indigo-700 dark:text-indigo-300'
                    : step.status === 'failed'
                      ? 'text-rose-700 dark:text-rose-300'
                      : 'text-slate-700 dark:text-slate-200'
                "
              >
                {{ step.title }}
              </span>
              <!-- 如果这一步调用了具名工具，显示安静等宽小标 -->
              <span
                v-if="step.toolName"
                class="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-500 dark:bg-slate-800 dark:text-slate-400"
              >
                {{ step.toolName }}
              </span>
            </div>
            <!-- 展示每一步精确毫秒/秒耗时 -->
            <span
              v-if="step.durationMs != null"
              class="font-mono text-[10px] text-slate-400"
            >
              {{ formatLatency(step.durationMs) }}
            </span>
          </div>

          <!-- 一行简明的中文进度或命中说明 -->
          <p
            v-if="step.detail"
            class="mt-0.5 text-[11px] leading-relaxed text-slate-500 dark:text-slate-400"
          >
            {{ step.detail }}
          </p>
        </li>
      </ol>

      <!-- 如果大模型输出了深度推理片段（如 DeepSeek reasoning_content），用柔和可折叠引文框展示 -->
      <div
        v-if="reasoningText && reasoningText.trim()"
        class="mt-3 rounded-xl border border-slate-200/70 bg-[#fafbfc] p-2.5 dark:border-slate-800 dark:bg-[#0d1017]"
        data-testid="reasoning-box"
      >
        <button
          type="button"
          class="flex w-full items-center justify-between text-[11px] font-medium text-slate-500 hover:text-slate-700 dark:text-slate-400 dark:hover:text-slate-200"
          @click="reasoningExpanded = !reasoningExpanded"
        >
          <span>模型思考草稿</span>
          <span class="font-mono text-[10px]">{{ reasoningExpanded ? '收起' : '展开全文' }}</span>
        </button>
        <p
          class="mt-1.5 whitespace-pre-wrap text-[11px] leading-relaxed text-slate-500 dark:text-slate-400"
          :class="reasoningExpanded || streaming ? '' : 'line-clamp-3'"
        >
          {{ reasoningText }}
        </p>
      </div>
    </div>
  </div>
</template>
