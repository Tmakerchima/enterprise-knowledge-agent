<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdownWithCitations } from '@/utils/markdown'

const props = defineProps<{
  content: string
}>()

const emit = defineEmits<{
  (e: 'citation-click', index: number): void
}>()

const renderedHtml = computed(() => renderMarkdownWithCitations(props.content))

function handleClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  const btn = target?.closest?.('[data-citation-index]') as HTMLElement | null
  if (!btn) return
  const index = Number(btn.getAttribute('data-citation-index'))
  if (Number.isFinite(index) && index > 0) {
    emit('citation-click', index)
  }
}
</script>

<template>
  <div class="eka-markdown" v-html="renderedHtml" @click="handleClick" />
</template>
