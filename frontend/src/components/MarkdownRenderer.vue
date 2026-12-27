<script setup lang="ts">
// 引入 Vue 的计算属性工具
import { computed } from 'vue'
// 引入把 Markdown 和 [1][2] 角标转成安全 HTML 的工具函数
import { renderMarkdownWithCitations } from '@/utils/markdown'

// 接收父组件传进来的 AI 回答原始 Markdown 文本
const props = defineProps<{
  content: string
}>()

// 声明点击事件：用户点到 [1] 这类引用角标时通知父组件
const emit = defineEmits<{
  (e: 'citation-click', index: number): void
}>()

// 每当回答文本变化（例如流式打字时），自动重新渲染成带角标的 HTML
const renderedHtml = computed(() => renderMarkdownWithCitations(props.content))

// 监听整个回答区域的点击，判断是不是点到了引用小角标
function handleClick(event: MouseEvent) {
  // 拿到实际被鼠标点中的网页元素
  const target = event.target as HTMLElement | null
  // 向上找最近的带引用编号属性的角标按钮
  const btn = target?.closest?.('[data-citation-index]') as HTMLElement | null
  // 没点中引用角标就直接结束，不打扰正常选中文字
  if (!btn) return
  // 把角标上的数字编号转成真正的数字
  const index = Number(btn.getAttribute('data-citation-index'))
  // 编号有效时通知父组件打开右侧原文抽屉并定位高亮
  if (Number.isFinite(index) && index > 0) {
    emit('citation-click', index)
  }
}
</script>

<template>
  <!-- 渲染排版好的 Markdown 正文，并代理处理所有引用角标点击 -->
  <div class="eka-markdown" v-html="renderedHtml" @click="handleClick" />
</template>
