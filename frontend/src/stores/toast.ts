import { defineStore } from 'pinia'
import { ref } from 'vue'

export type ToastKind = 'success' | 'error' | 'info' | 'warning'

export interface ToastItem {
  id: string
  kind: ToastKind
  title: string
  detail?: string
}

export const useToastStore = defineStore('toast', () => {
  const items = ref<ToastItem[]>([])

  function push(kind: ToastKind, title: string, detail?: string, durationMs = 4200) {
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
    items.value.push({ id, kind, title, detail })
    if (durationMs > 0) {
      setTimeout(() => remove(id), durationMs)
    }
    return id
  }

  function remove(id: string) {
    items.value = items.value.filter((t) => t.id !== id)
  }

  return {
    items,
    push,
    remove,
    success: (title: string, detail?: string) => push('success', title, detail),
    error: (title: string, detail?: string) => push('error', title, detail, 6000),
    info: (title: string, detail?: string) => push('info', title, detail),
    warning: (title: string, detail?: string) => push('warning', title, detail, 5000)
  }
})
