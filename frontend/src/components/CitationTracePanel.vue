<script setup lang="ts">
import { ref, watch } from 'vue'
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
import StatusBadge from './StatusBadge.vue'
import type { AgentRunState, AgentStepTrace, Citation } from '@/types/api'
import { formatCostUsd, formatLatency, formatScore } from '@/utils/format'
import { extractCompanyName } from '@/utils/corpusMeta'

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

const emit = defineEmits<{
  (e: 'update:tab', value: 'citations' | 'trace'): void
  (e: 'close'): void
}>()

const expandedMap = ref<Record<number, boolean>>({})

watch(
  () => props.selectedCitationIndex,
  (idx) => {
    if (idx != null) {
      expandedMap.value[idx] = true
    }
  }
)

function toggleExpand(index: number) {
  expandedMap.value[index] = !expandedMap.value[index]
}

function formatJson(raw?: string | null): string {
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}
</script>

<template>
  <aside
    class="flex h-full w-full flex-col border-l border-slate-200/90 bg-slate-50/70 dark:border-slate-800/90 dark:bg-[#0e1118]"
  >
    <!-- Header Tabs -->
    <div
      class="flex items-center justify-between border-b border-slate-200/90 px-3 py-2.5 dark:border-slate-800/90"
    >
      <div class="flex items-center gap-1 rounded-lg bg-slate-200/60 p-0.5 dark:bg-slate-800/80">
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-all"
          :class="
            tab === 'citations'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
          "
          @click="emit('update:tab', 'citations')"
        >
          <BookOpen class="h-3.5 w-3.5" />
          引用来源
          <span
            class="rounded-full bg-indigo-100 px-1.5 py-0.2 font-mono text-[10px] text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
          >
            {{ citations.length }}
          </span>
        </button>
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-all"
          :class="
            tab === 'trace'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
          "
          @click="emit('update:tab', 'trace')"
        >
          <GitBranch class="h-3.5 w-3.5" />
          Agent Trace
          <span
            class="rounded-full bg-slate-200 px-1.5 py-0.2 font-mono text-[10px] text-slate-700 dark:bg-slate-700 dark:text-slate-300"
          >
            {{ steps.length }}
          </span>
        </button>
      </div>

      <button
        type="button"
        class="btn-ghost !p-1"
        title="折叠右侧面板"
        @click="emit('close')"
      >
        <X class="h-4 w-4" />
      </button>
    </div>

    <!-- Citations Tab -->
    <div v-if="tab === 'citations'" class="flex-1 space-y-2.5 overflow-y-auto p-3">
      <div
        v-if="citations.length === 0"
        class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 px-4 py-10 text-center dark:border-slate-800"
      >
        <BookOpen class="h-7 w-7 text-slate-300 dark:text-slate-600" />
        <p class="mt-2 text-xs font-medium text-slate-600 dark:text-slate-400">暂无引用来源</p>
        <p class="mt-1 text-[11px] text-slate-400 dark:text-slate-500">
          发送企业知识问题后，命中的政策原文切片和置信度将在此展示。
        </p>
      </div>

      <div
        v-for="cit in citations"
        :key="`${cit.index}-${cit.chunkId || cit.fileName}`"
        class="card cursor-pointer p-3 transition-all"
        :class="
          selectedCitationIndex === cit.index
            ? 'ring-2 ring-indigo-500/70 dark:ring-indigo-400/70'
            : 'hover:border-slate-300 dark:hover:border-slate-700'
        "
        data-testid="citation-item"
        @click="toggleExpand(cit.index)"
      >
        <div class="flex items-start justify-between gap-2">
          <div class="flex min-w-0 items-center gap-2">
            <span
              class="inline-flex h-5 min-w-[22px] shrink-0 items-center justify-center rounded bg-indigo-600 px-1 font-mono text-[11px] font-semibold text-white dark:bg-indigo-500"
            >
              {{ cit.index }}
            </span>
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

          <button type="button" class="text-slate-400 hover:text-slate-600 dark:hover:text-slate-200">
            <ChevronUp v-if="expandedMap[cit.index]" class="h-4 w-4" />
            <ChevronDown v-else class="h-4 w-4" />
          </button>
        </div>

        <div class="mt-2 flex flex-wrap items-center gap-1.5">
          <span
            class="rounded bg-indigo-50 px-1.5 py-0.5 text-[10px] font-semibold text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300"
            data-testid="citation-workspace-badge"
          >
            {{ cit.workspaceName || extractCompanyName({ title: cit.documentTitle, fileName: cit.fileName }) }}
          </span>
          <span
            v-if="cit.sectionTitle"
            class="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600 dark:bg-slate-800 dark:text-slate-300"
          >
            {{ cit.sectionTitle }}
          </span>
          <span
            v-if="cit.score != null"
            class="rounded bg-emerald-50 px-1.5 py-0.5 font-mono text-[11px] text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-300"
          >
            Score {{ formatScore(cit.score) }}
          </span>
          <StatusBadge v-if="cit.accessLevel" kind="access" :value="cit.accessLevel" />
        </div>

        <p
          class="mt-2 rounded-lg bg-slate-50 p-2 text-xs leading-relaxed text-slate-700 dark:bg-[#0b0d12] dark:text-slate-300"
          :class="expandedMap[cit.index] ? 'whitespace-pre-wrap' : 'line-clamp-3'"
        >
          {{ cit.snippet }}
        </p>
      </div>
    </div>

    <!-- Agent Trace Tab -->
    <div v-else class="flex-1 space-y-3 overflow-y-auto p-3">
      <!-- Run metrics summary -->
      <div v-if="runMeta.runId" class="card p-3">
        <div class="flex items-center justify-between gap-2">
          <span class="font-mono text-[11px] text-slate-500 dark:text-slate-400">
            Run {{ runMeta.runId.slice(0, 8) }}
          </span>
          <StatusBadge v-if="runMeta.state" kind="agent" :value="runMeta.state" />
        </div>
        <div class="mt-2.5 grid grid-cols-3 gap-2 text-center">
          <div class="rounded-lg bg-slate-50 p-2 dark:bg-[#0b0d12]">
            <Clock class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ formatLatency(runMeta.latencyMs) }}
            </p>
            <p class="text-[10px] text-slate-500">耗时</p>
          </div>
          <div class="rounded-lg bg-slate-50 p-2 dark:bg-[#0b0d12]">
            <Cpu class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ runMeta.totalTokens ?? '—' }}
            </p>
            <p class="text-[10px] text-slate-500">Tokens</p>
          </div>
          <div class="rounded-lg bg-slate-50 p-2 dark:bg-[#0b0d12]">
            <Coins class="mx-auto h-3.5 w-3.5 text-slate-400" />
            <p class="mt-1 font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ formatCostUsd(runMeta.estimatedCostUsd) }}
            </p>
            <p class="text-[10px] text-slate-500">估算成本</p>
          </div>
        </div>
      </div>

      <div
        v-if="steps.length === 0"
        class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 px-4 py-10 text-center dark:border-slate-800"
      >
        <GitBranch class="h-7 w-7 text-slate-300 dark:text-slate-600" />
        <p class="mt-2 text-xs font-medium text-slate-600 dark:text-slate-400">暂无执行轨迹</p>
        <p class="mt-1 text-[11px] text-slate-400 dark:text-slate-500">
          Agent 状态机流转、工具校验参数和步骤耗时将实时记录在此。
        </p>
      </div>

      <ol v-else class="relative ml-2 space-y-3 border-l border-slate-200 pl-4 dark:border-slate-800">
        <li
          v-for="(step, idx) in steps"
          :key="step.id || idx"
          class="relative"
        >
          <span
            class="absolute -left-[21px] top-1.5 h-2.5 w-2.5 rounded-full border-2 border-white dark:border-[#0e1118]"
            :class="
              step.errorMessage
                ? 'bg-rose-500'
                : step.toState === 'COMPLETED'
                  ? 'bg-emerald-500'
                  : 'bg-indigo-500'
            "
          />
          <div class="card p-2.5">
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

            <p v-if="step.stepName" class="mt-1 font-mono text-[11px] text-slate-600 dark:text-slate-300">
              {{ step.stepName }}
              <span v-if="step.status" class="ml-1 opacity-70">({{ step.status }})</span>
            </p>

            <div v-if="step.toolName" class="mt-1.5">
              <span
                class="inline-flex items-center rounded bg-indigo-50 px-1.5 py-0.5 font-mono text-[11px] font-medium text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300"
              >
                tool: {{ step.toolName }}
              </span>
            </div>

            <pre
              v-if="step.inputJson && step.inputJson !== '{}'"
              class="mt-1.5 max-h-28 overflow-auto rounded bg-slate-900 p-2 font-mono text-[11px] text-slate-100 dark:bg-[#090b10]"
            >{{ formatJson(step.inputJson) }}</pre>

            <pre
              v-if="step.outputJson && step.outputJson !== '{}'"
              class="mt-1.5 max-h-28 overflow-auto rounded bg-slate-50 p-2 font-mono text-[11px] text-slate-600 dark:bg-[#0b0d12] dark:text-slate-400"
            >{{ formatJson(step.outputJson) }}</pre>

            <p
              v-if="step.errorMessage"
              class="mt-1.5 rounded bg-rose-50 p-1.5 text-[11px] text-rose-700 dark:bg-rose-950/40 dark:text-rose-300"
            >
              {{ step.errorMessage }}
            </p>
          </div>
        </li>
      </ol>
    </div>
  </aside>
</template>
