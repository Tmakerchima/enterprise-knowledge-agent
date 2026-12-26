<script setup lang="ts">
import { computed } from 'vue'
import {
  accessLevelLabel,
  agentStateLabel,
  documentStatusLabel
} from '@/utils/format'

const props = defineProps<{
  kind: 'document' | 'agent' | 'access' | 'approval' | 'role' | 'mode'
  value?: string | null
  pulse?: boolean
}>()

const label = computed(() => {
  const v = props.value || ''
  switch (props.kind) {
    case 'document':
      return documentStatusLabel(v)
    case 'agent':
      return agentStateLabel(v)
    case 'access':
      return accessLevelLabel(v)
    case 'approval':
      return v === 'PENDING' ? '待审批' : v === 'APPROVED' ? '已批准' : v === 'REJECTED' ? '已拒绝' : v
    case 'role':
      return v === 'GLOBAL_ADMIN'
        ? '全球管理员 GLOBAL_ADMIN'
        : v === 'ADMIN'
          ? '管理员 ADMIN'
          : v === 'MEMBER'
            ? '成员 MEMBER'
            : v
    case 'mode':
      return v === 'HYBRID' ? 'Hybrid 混合' : v === 'VECTOR' ? 'Vector 向量' : v === 'KEYWORD' ? 'Keyword 关键词' : v
    default:
      return v
  }
})

const colorClasses = computed(() => {
  const v = props.value || ''
  if (props.kind === 'document') {
    if (v === 'READY') return 'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/25'
    if (v === 'FAILED') return 'bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/25'
    return 'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/25'
  }
  if (props.kind === 'agent') {
    if (v === 'COMPLETED') return 'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/25'
    if (v === 'FAILED') return 'bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/25'
    if (v === 'AWAITING_APPROVAL') return 'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/25'
    if (v === 'INTERRUPTED') return 'bg-slate-100 text-slate-700 ring-slate-500/20 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-600/40'
    return 'bg-indigo-50 text-indigo-700 ring-indigo-600/20 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/25'
  }
  if (props.kind === 'access') {
    if (v === 'ADMIN_ONLY') return 'bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/25'
    if (v === 'FINANCE') return 'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/25'
    return 'bg-slate-100 text-slate-700 ring-slate-500/15 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-700'
  }
  if (props.kind === 'approval') {
    if (v === 'APPROVED') return 'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/25'
    if (v === 'REJECTED') return 'bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/25'
    return 'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/25'
  }
  if (props.kind === 'role') {
    if (v === 'GLOBAL_ADMIN') return 'bg-gradient-to-r from-violet-50 to-amber-50 text-violet-800 ring-violet-500/30 dark:from-violet-500/20 dark:to-amber-500/15 dark:text-amber-200 dark:ring-violet-400/35'
    if (v === 'ADMIN') return 'bg-indigo-50 text-indigo-700 ring-indigo-600/20 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/25'
    return 'bg-slate-100 text-slate-700 ring-slate-500/15 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-700'
  }
  return 'bg-indigo-50 text-indigo-700 ring-indigo-600/20 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/25'
})

const showDot = computed(() => {
  if (props.pulse) return true
  const v = props.value || ''
  if (props.kind === 'document') {
    return ['PENDING', 'PARSING', 'CHUNKING', 'EMBEDDING'].includes(v)
  }
  if (props.kind === 'agent') {
    return ['CREATED', 'PLANNING', 'TOOL_VALIDATION', 'RETRIEVING', 'TOOL_EXECUTING', 'SYNTHESIZING'].includes(v)
  }
  return false
})
</script>

<template>
  <span class="badge whitespace-nowrap" :class="colorClasses">
    <span
      v-if="showDot"
      class="h-1.5 w-1.5 animate-pulse rounded-full bg-current"
    />
    {{ label }}
  </span>
</template>
