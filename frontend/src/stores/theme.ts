import { defineStore } from 'pinia'
import { ref } from 'vue'

export type ThemeMode = 'light' | 'dark'

const STORAGE_KEY = 'eka_theme'

export const useThemeStore = defineStore('theme', () => {
  const mode = ref<ThemeMode>('light')

  function applyTheme(next: ThemeMode) {
    mode.value = next
    if (typeof document !== 'undefined') {
      document.documentElement.classList.toggle('dark', next === 'dark')
    }
    try {
      localStorage.setItem(STORAGE_KEY, next)
    } catch {
      // ignore storage failure in private mode
    }
  }

  function init() {
    try {
      const saved = localStorage.getItem(STORAGE_KEY) as ThemeMode | null
      if (saved === 'light' || saved === 'dark') {
        applyTheme(saved)
        return
      }
      if (typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches) {
        applyTheme('dark')
        return
      }
    } catch {
      // ignore
    }
    applyTheme('light')
  }

  function toggle() {
    applyTheme(mode.value === 'dark' ? 'light' : 'dark')
  }

  return {
    mode,
    init,
    applyTheme,
    toggle
  }
})
