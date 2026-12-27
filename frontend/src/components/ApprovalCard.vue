<script setup lang="ts">
// 引入 Vue 的计算属性和响应式变量
import { computed, ref } from 'vue'
// 引入警报、同意、拒绝和加载中图标
import { ShieldAlert, Check, X, Loader2 } from 'lucide-vue-next'
// 引入统一状态小标签组件
import StatusBadge from './StatusBadge.vue'
// 引入审批单的数据结构类型
import type { ApprovalRequest } from '@/types/api'
// 引入日期时间格式化工具
import { formatDateTime } from '@/utils/format'

// 声明父组件传入的参数：审批单对象、当前用户是否有审批权、提交中状态
const props = defineProps<{
  approval: ApprovalRequest
  canApprove: boolean
  busy?: boolean
}>()

// 声明向父组件汇报的事件：管理员点了“批准”或“拒绝”
const emit = defineEmits<{
  (e: 'decide', payload: { approvalId: string; runId: string; approved: boolean; comment: string }): void
}>()

// 保存管理员在输入框里填写的审批意见
const comment = ref('')

// 把机器用的 JSON 参数整理成带缩进、方便人眼核对的漂亮文本
const formattedArgs = computed(() => {
  // 如果后端传来了参数 JSON 字符串，就尝试美化排版
  if (props.approval.argumentsJson) {
    try {
      // 解析后再按 2 空格缩进重新格式化
      return JSON.stringify(JSON.parse(props.approval.argumentsJson), null, 2)
    } catch {
      // 如果不是标准 JSON 就原样展示，不让页面报错
      return props.approval.argumentsJson
    }
  }
  // 没有任何参数时显示空对象
  return '{}'
})

// 管理员点击“批准执行”或“拒绝操作”时，把决定打包交给父组件发送给后端
function submit(approved: boolean) {
  emit('decide', {
    // 这张审批单的唯一编号
    approvalId: props.approval.id,
    // 关联的 Agent 运行编号
    runId: props.approval.runId,
    // true 代表批准，false 代表拒绝
    approved,
    // 去掉审批意见前后多余空格
    comment: comment.value.trim()
  })
}
</script>

<template>
  <!-- 柔和琥珀边框的人工审批门控卡片，提醒这是需要人类点头的敏感操作 -->
  <div
    class="rounded-2xl border border-amber-200/80 bg-amber-50/45 p-4 dark:border-amber-800/60 dark:bg-amber-950/15"
    data-testid="approval-card"
  >
    <!-- 顶部标题栏：图标、工具名和当前审批状态 -->
    <div class="flex flex-wrap items-center justify-between gap-2">
      <!-- 左侧标题与工具名称 -->
      <div class="flex items-center gap-2.5">
        <!-- 温和盾牌小图标 -->
        <div
          class="flex h-7 w-7 items-center justify-center rounded-xl bg-amber-100/90 text-amber-700 dark:bg-amber-900/40 dark:text-amber-300"
        >
          <ShieldAlert class="h-4 w-4" />
        </div>
        <!-- 标题与被触发的敏感工具英文名 -->
        <div>
          <p class="text-sm font-semibold text-slate-900 dark:text-slate-100">
            人工审批门控
          </p>
          <p class="font-mono text-[11px] text-slate-500 dark:text-slate-400">
            Tool · {{ approval.toolName }}
          </p>
        </div>
      </div>
      <!-- 右侧当前审批状态胶囊 -->
      <StatusBadge kind="approval" :value="approval.status" />
    </div>

    <!-- 如果有操作摘要，用清晰正文告诉管理员 AI 想干什么 -->
    <p
      v-if="approval.actionSummary"
      class="mt-3 text-sm leading-relaxed text-slate-700 dark:text-slate-200"
    >
      {{ approval.actionSummary }}
    </p>

    <!-- 展示已经通过校验的完整参数清单，方便管理员把关 -->
    <div class="mt-3">
      <!-- 参数小标题 -->
      <p class="mb-1.5 text-[11px] font-medium text-slate-500 dark:text-slate-400">
        已校验参数
      </p>
      <!-- 等宽字体展示 JSON 参数，超出高度可滚动 -->
      <pre
        class="max-h-40 overflow-auto rounded-xl border border-amber-200/70 bg-white/90 p-3 font-mono text-xs text-slate-800 dark:border-amber-900/50 dark:bg-[#0d1017] dark:text-slate-200"
      >{{ formattedArgs }}</pre>
    </div>

    <!-- 审批单还在等待处理时展示操作区；已处理则展示历史结论 -->
    <div v-if="approval.status === 'PENDING'" class="mt-4 space-y-2.5">
      <!-- 有管理员权限时，显示意见框和批准/拒绝按钮；普通员工只看到温和提示 -->
      <template v-if="canApprove">
        <!-- 审批意见输入框 -->
        <input
          v-model="comment"
          type="text"
          class="input-field text-xs"
          placeholder="审批意见（可选，如：已核对条款，批准发布）"
          :disabled="busy"
        />
        <!-- 批准与拒绝两个动作按钮 -->
        <div class="flex items-center gap-2">
          <!-- 批准按钮：柔和翠绿主动作 -->
          <button
            type="button"
            class="btn-primary !bg-emerald-600 hover:!bg-emerald-700 dark:!bg-emerald-500 dark:hover:!bg-emerald-400"
            :disabled="busy"
            data-testid="approve-btn"
            @click="submit(true)"
          >
            <!-- 提交中显示转圈动画，平时显示对勾图标 -->
            <Loader2 v-if="busy" class="h-3.5 w-3.5 animate-spin" />
            <Check v-else class="h-3.5 w-3.5" />
            批准执行
          </button>
          <!-- 拒绝按钮：克制浅红警示动作 -->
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
        class="rounded-xl border border-amber-200/70 bg-white/70 px-3 py-2 text-xs text-amber-800 dark:border-amber-900/50 dark:bg-amber-950/30 dark:text-amber-300"
      >
        此敏感操作需要管理员（ADMIN）审批后才能执行，请通知管理员处理。
      </p>
    </div>
    <div
      v-else
      class="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-amber-200/60 pt-2.5 text-xs text-slate-600 dark:border-amber-900/50 dark:text-slate-400"
    >
      <!-- 展示最终审批备注和审批人姓名 -->
      <span>
        审批意见：{{ approval.reviewComment || '无备注' }}
        <template v-if="approval.reviewedByName"> · {{ approval.reviewedByName }}</template>
      </span>
      <!-- 展示审批完成时间 -->
      <span v-if="approval.reviewedAt" class="font-mono text-[11px]">
        {{ formatDateTime(approval.reviewedAt) }}
      </span>
    </div>
  </div>
</template>
