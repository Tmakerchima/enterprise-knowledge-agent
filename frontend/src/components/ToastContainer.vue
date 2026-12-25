<script setup lang="ts">
import { CheckCircle2, AlertCircle, Info, AlertTriangle, X } from 'lucide-vue-next'
import { useToastStore } from '@/stores/toast'

const toast = useToastStore()
</script>

<template>
  <div
    class="pointer-events-none fixed right-4 top-4 z-50 flex w-full max-w-sm flex-col gap-2"
    aria-live="polite"
  >
    <TransitionGroup
      enter-active-class="transition duration-200 ease-out"
      enter-from-class="translate-y-2 opacity-0"
      enter-to-class="translate-y-0 opacity-100"
      leave-active-class="transition duration-150 ease-in"
      leave-from-class="opacity-100"
      leave-to-class="translate-x-4 opacity-0"
    >
      <div
        v-for="item in toast.items"
        :key="item.id"
        class="pointer-events-auto flex items-start gap-3 rounded-xl border bg-white/95 p-3.5 shadow-popover backdrop-blur dark:bg-[#161a24]/95"
        :class="{
          'border-emerald-200 dark:border-emerald-900/70': item.kind === 'success',
          'border-rose-200 dark:border-rose-900/70': item.kind === 'error',
          'border-amber-200 dark:border-amber-900/70': item.kind === 'warning',
          'border-slate-200 dark:border-slate-700': item.kind === 'info'
        }"
      >
        <CheckCircle2
          v-if="item.kind === 'success'"
          class="mt-0.5 h-4 w-4 shrink-0 text-emerald-600 dark:text-emerald-400"
        />
        <AlertCircle
          v-else-if="item.kind === 'error'"
          class="mt-0.5 h-4 w-4 shrink-0 text-rose-600 dark:text-rose-400"
        />
        <AlertTriangle
          v-else-if="item.kind === 'warning'"
          class="mt-0.5 h-4 w-4 shrink-0 text-amber-600 dark:text-amber-400"
        />
        <Info v-else class="mt-0.5 h-4 w-4 shrink-0 text-indigo-600 dark:text-indigo-400" />

        <div class="min-w-0 flex-1">
          <p class="text-sm font-medium text-slate-900 dark:text-slate-100">{{ item.title }}</p>
          <p v-if="item.detail" class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            {{ item.detail }}
          </p>
        </div>

        <button
          type="button"
          class="rounded p-0.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800 dark:hover:text-slate-200"
          @click="toast.remove(item.id)"
        >
          <X class="h-3.5 w-3.5" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>
