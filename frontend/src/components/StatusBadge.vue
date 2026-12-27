<script setup lang="ts">
// 引入 Vue 的计算属性工具
import { computed } from 'vue'
// 引入把英文状态码翻译成中文人话的小工具
import {
  accessLevelLabel,
  agentStateLabel,
  documentStatusLabel
} from '@/utils/format'

// 声明父组件传入的参数：标签类别、具体状态值、是否闪烁小圆点
const props = defineProps<{
  kind: 'document' | 'agent' | 'access' | 'approval' | 'role' | 'mode'
  value?: string | null
  pulse?: boolean
}>()

// 根据标签类别把后端英文状态转换成简洁易懂的中文显示文字
const label = computed(() => {
  // 防止空值报错，默认给空字符串
  const v = props.value || ''
  // 按不同业务场景分流翻译
  switch (props.kind) {
    // 文档索引进度状态
    case 'document':
      return documentStatusLabel(v)
    // AI Agent 状态机当前所在步骤
    case 'agent':
      return agentStateLabel(v)
    // 文档保密级别
    case 'access':
      return accessLevelLabel(v)
    // 敏感操作的人工审批结果
    case 'approval':
      return v === 'PENDING' ? '待审批' : v === 'APPROVED' ? '已批准' : v === 'REJECTED' ? '已拒绝' : v
    // 用户身份角色
    case 'role':
      return v === 'GLOBAL_ADMIN'
        ? '全球管理员 GLOBAL_ADMIN'
        : v === 'ADMIN'
          ? '管理员 ADMIN'
          : v === 'MEMBER'
            ? '成员 MEMBER'
            : v
    // 知识库检索模式
    case 'mode':
      return v === 'HYBRID' ? 'Hybrid 混合' : v === 'VECTOR' ? 'Vector 向量' : v === 'KEYWORD' ? 'Keyword 关键词' : v
    // 兜底原样返回
    default:
      return v
  }
})

// 为每种状态匹配克制、低视觉噪音的浅底柔边配色
const colorClasses = computed(() => {
  // 取出当前状态值
  const v = props.value || ''
  // 文档处理状态配色
  if (props.kind === 'document') {
    // 处理完成用平静浅绿
    if (v === 'READY') return 'bg-emerald-50/80 text-emerald-700 ring-emerald-600/15 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/20'
    // 处理失败用柔和浅红
    if (v === 'FAILED') return 'bg-rose-50/80 text-rose-700 ring-rose-600/15 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/20'
    // 排队解析中用温和浅琥珀
    return 'bg-amber-50/80 text-amber-700 ring-amber-600/15 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/20'
  }
  // Agent 运行状态配色
  if (props.kind === 'agent') {
    // 执行完成
    if (v === 'COMPLETED') return 'bg-emerald-50/80 text-emerald-700 ring-emerald-600/15 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/20'
    // 执行失败
    if (v === 'FAILED') return 'bg-rose-50/80 text-rose-700 ring-rose-600/15 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/20'
    // 等待管理员审批
    if (v === 'AWAITING_APPROVAL') return 'bg-amber-50/80 text-amber-700 ring-amber-600/15 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/20'
    // 已人工中断
    if (v === 'INTERRUPTED') return 'bg-slate-100 text-slate-600 ring-slate-500/15 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-600/30'
    // 正在思考或检索中，统一用平静靛蓝
    return 'bg-indigo-50/80 text-indigo-700 ring-indigo-600/15 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/20'
  }
  // 文档密级配色：尽量柔和，不刺眼
  if (props.kind === 'access') {
    // 仅管理员可见的机密文档
    if (v === 'ADMIN_ONLY') return 'bg-rose-50/75 text-rose-700 ring-rose-600/15 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/20'
    // 财务与管理员可见文档
    if (v === 'FINANCE') return 'bg-amber-50/75 text-amber-700 ring-amber-600/15 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/20'
    // 全员可见文档使用安静中性灰
    return 'bg-slate-100/90 text-slate-600 ring-slate-500/10 dark:bg-slate-800/80 dark:text-slate-300 dark:ring-slate-700'
  }
  // 人工审批状态配色
  if (props.kind === 'approval') {
    // 已批准
    if (v === 'APPROVED') return 'bg-emerald-50/80 text-emerald-700 ring-emerald-600/15 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/20'
    // 已拒绝
    if (v === 'REJECTED') return 'bg-rose-50/80 text-rose-700 ring-rose-600/15 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/20'
    // 等待审批
    return 'bg-amber-50/80 text-amber-700 ring-amber-600/15 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/20'
  }
  // 账号角色徽章配色
  if (props.kind === 'role') {
    // 全球管理员使用清晰高对比度紫底白字
    if (v === 'GLOBAL_ADMIN') return 'bg-violet-600 text-white ring-violet-700/20 dark:bg-violet-500 dark:text-white dark:ring-violet-400/30'
    // 公司管理员使用柔和靛蓝
    if (v === 'ADMIN') return 'bg-indigo-50/80 text-indigo-700 ring-indigo-600/15 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/20'
    // 普通员工使用安静灰底
    return 'bg-slate-100/90 text-slate-600 ring-slate-500/10 dark:bg-slate-800/80 dark:text-slate-300 dark:ring-slate-700'
  }
  // 默认模式胶囊用安静靛蓝
  return 'bg-indigo-50/80 text-indigo-700 ring-indigo-600/15 dark:bg-indigo-500/15 dark:text-indigo-300 dark:ring-indigo-400/20'
})

// 判断是否需要在文字前面显示一颗呼吸闪烁的“进行中”小圆点
const showDot = computed(() => {
  // 如果外部强制要求闪烁就直接显示
  if (props.pulse) return true
  // 取出状态值
  const v = props.value || ''
  // 文档还在后台异步处理阶段时显示圆点
  if (props.kind === 'document') {
    return ['PENDING', 'PARSING', 'CHUNKING', 'EMBEDDING'].includes(v)
  }
  // Agent 还在思考、检索或生成阶段时显示圆点
  if (props.kind === 'agent') {
    return ['CREATED', 'PLANNING', 'TOOL_VALIDATION', 'RETRIEVING', 'TOOL_EXECUTING', 'SYNTHESIZING'].includes(v)
  }
  // 已结束状态不需要闪烁打扰视线
  return false
})
</script>

<template>
  <!-- 柔和紧凑的状态标签胶囊，禁止文字换行 -->
  <span class="badge whitespace-nowrap" :class="colorClasses">
    <!-- 进行中状态才显示的呼吸小圆点 -->
    <span
      v-if="showDot"
      class="h-1.5 w-1.5 animate-pulse rounded-full bg-current"
    />
    <!-- 翻译后的中文状态文字 -->
    {{ label }}
  </span>
</template>
