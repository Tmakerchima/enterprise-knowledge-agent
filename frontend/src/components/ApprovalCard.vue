<script setup lang="ts">
import { computed, ref } from 'vue'
import { ShieldAlert, Check, X, Loader2 } from 'lucide-vue-next'
import StatusBadge from './StatusBadge.vue'
import type { ApprovalRequest } from '@/types/api'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  approval: ApprovalRequest
  canApprove: boolean
  busy?: boolean
}>()

const emit = defineEmits<{
  (e: 'decide', payload: { approvalId: string; runId: string; approved: boolean; comment: string }): void
}>()

const comment = ref('')

const formattedArgs = computed(() => {
  if (props.approval.argumentsJson) {
    try {
      return JSON.stringify(JSON.parse(props.approval.argumentsJson), null, 2)
    } catch {
      return props.approval.argumentsJson
    }
  }
  return '{}'
})

function submit(approved: boolean) {
  emit('decide', {
    approvalId: props.approval.id,
    runId: props.approval.runId,
    approved,
    comment: comment.value.trim()
  })
}
</script>

<template>
  <div
    class="rounded-xl border border-amber-200/90 bg-amber-50/60 p-4 dark:border-amber-800/70 dark:bg-amber-950/20"
    data-testid="approval-card"
  >
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="flex items-center gap-2">
        <div
          class="flex h-7 w-7 items-center justify-center rounded-lg bg-amber-100 text-amber-700 dark:bg-amber-900/50 dark:text-amber-300"
        >
          <ShieldAlert class="h-4 w-4" />
        </div>
        <div>
          <p class="text-sm font-semibold text-slate-900 dark:text-slate-100">
            人工审批门控 · Sensitive Action Gate
          </p>
          <p class="font-mono text-xs text-slate-500 dark:text-slate-400">
            Tool: {{ approval.toolName }}
          </p>
        </div>
      </div>
      <StatusBadge kind="approval" :value="approval.status" />
    </div>

    <p
      v-if="approval.actionSummary"
      class="mt-2.5 text-sm text-slate-700 dark:text-slate-200"
    >
      {{ approval.actionSummary }}
    </p>

    <div class="mt-3">
      <p class="mb-1 text-[11px] font-medium uppercase tracking-wider text-slate-500 dark:text-slate-400">
        Validated Tool Arguments
      </p>
      <pre
        class="max-h-40 overflow-auto rounded-lg border border-amber-200/80 bg-white/90 p-2.5 font-mono text-xs text-slate-800 dark:border-amber-900/60 dark:bg-[#0d1017] dark:text-slate-200"
      >{{ formattedArgs }}</pre>
    </div>

    <div v-if="approval.status === 'PENDING'" class="mt-3.5 space-y-2.5">
      <template v-if="canApprove">
        <input
          v-model="comment"
          type="text"
          class="input-field text-xs"
          placeholder="审批意见（可选，例如：已核对政策条款，批准发布）"
          :disabled="busy"
        />
        <div class="flex items-center gap-2">
          <button
            type="button"
            class="btn-primary !bg-emerald-600 hover:!bg-emerald-700 dark:!bg-emerald-500 dark:hover:!bg-emerald-400"
            :disabled="busy"
            data-testid="approve-btn"
            @click="submit(true)"
          >
            <Loader2 v-if="busy" class="h-3.5 w-3.5 animate-spin" />
            <Check v-else class="h-3.5 w-3.5" />
            批准执行
          </button>
          <button
            type="button"
            class="btn-danger"
            :disabled="busy"
            data-testid="reject-btn"
            @click="submit(false)"
          >
            <X class="h-3.5 w-3.5" />
            拒绝操作
          </button>
        </div>
      </template>
      <p
        v-else
        class="rounded-lg border border-amber-200/70 bg-white/70 px-3 py-2 text-xs text-amber-800 dark:border-amber-900/50 dark:bg-amber-950/40 dark:text-amber-300"
      >
        此敏感外部操作需要工作区管理员（ADMIN）审批后方可执行，请通知管理员在审批队列中处理。
      </p>
    </div>

    <div
      v-else
      class="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-amber-200/60 pt-2.5 text-xs text-slate-600 dark:border-amber-900/50 dark:text-slate-400"
    >
      <span>
        审批意见：{{ approval.reviewComment || '无备注' }}
        <template v-if="approval.reviewedByName"> · 审批人：{{ approval.reviewedByName }}</template>
      </span>
      <span v-if="approval.reviewedAt" class="font-mono text-[11px]">
        {{ formatDateTime(approval.reviewedAt) }}
      </span>
    </div>
  </div>
</template>
