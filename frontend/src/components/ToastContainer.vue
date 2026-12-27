<script setup lang="ts">
// 引入成功、报错、提示、警告和关闭的小图标
import { CheckCircle2, AlertCircle, Info, AlertTriangle, X } from 'lucide-vue-next'
// 引入管理所有提示气泡的全局仓库
import { useToastStore } from '@/stores/toast'

// 拿到提示气泡仓库，用来读取列表和手动关闭
const toast = useToastStore()
</script>

<template>
  <!-- 固定在屏幕右上角的提示气泡队列，不阻挡下面按钮点击 -->
  <div
    class="pointer-events-none fixed right-5 top-5 z-50 flex w-full max-w-sm flex-col gap-2.5"
    aria-live="polite"
  >
    <!-- 给气泡加上平滑的淡入滑出动画 -->
    <TransitionGroup
      enter-active-class="transition duration-200 ease-out"
      enter-from-class="translate-y-2 opacity-0"
      enter-to-class="translate-y-0 opacity-100"
      leave-active-class="transition duration-150 ease-in"
      leave-from-class="opacity-100"
      leave-to-class="translate-x-4 opacity-0"
    >
      <!-- 循环渲染每一条正在显示的提示气泡 -->
      <div
        v-for="item in toast.items"
        :key="item.id"
        class="pointer-events-auto flex items-start gap-3 rounded-2xl border bg-white/95 p-3.5 shadow-popover backdrop-blur dark:bg-[#171c28]/95"
        :class="{
          'border-emerald-200/80 dark:border-emerald-900/60': item.kind === 'success',
          'border-rose-200/80 dark:border-rose-900/60': item.kind === 'error',
          'border-amber-200/80 dark:border-amber-900/60': item.kind === 'warning',
          'border-slate-200/80 dark:border-slate-700/80': item.kind === 'info'
        }"
      >
        <!-- 按提示类型挑选对应的温和状态图标 -->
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

        <!-- 提示标题与可选的补充说明文字 -->
        <div class="min-w-0 flex-1">
          <!-- 主提示标题 -->
          <p class="text-sm font-medium text-slate-900 dark:text-slate-100">{{ item.title }}</p>
          <!-- 如果有详细说明就显示在下方 -->
          <p v-if="item.detail" class="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            {{ item.detail }}
          </p>
        </div>

        <!-- 点击叉号可立刻手动关掉这条提示 -->
        <button
          type="button"
          class="rounded-lg p-1 text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800 dark:hover:text-slate-200"
          @click="toast.remove(item.id)"
        >
          <X class="h-3.5 w-3.5" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>
