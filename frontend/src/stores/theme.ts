// 引入 Pinia 仓库定义工具和 Vue 响应式盒子 ref
import { defineStore } from 'pinia'
import { ref } from 'vue'

// 主题模式只允许是白天（light）或黑夜（dark）
export type ThemeMode = 'light' | 'dark'

// 存在浏览器本地小抽屉里的主题键名
const STORAGE_KEY = 'eka_theme'

// 定义负责切换深浅色主题的全局小管家
export const useThemeStore = defineStore('theme', () => {
  // 记录当前是白天还是黑夜，默认先用白天模式
  const mode = ref<ThemeMode>('light')

  // 把选好的主题真正涂到网页上，并存进浏览器记住
  function applyTheme(next: ThemeMode) {
    // 更新当前主题状态
    mode.value = next
    // 只要在浏览器环境里，就给网页根标签加上或去掉 dark 样式类
    if (typeof document !== 'undefined') {
      // 暗黑模式就加上 dark 类名，白天模式就摘掉
      document.documentElement.classList.toggle('dark', next === 'dark')
    }
    // 试着把用户的选择记进浏览器本地存储
    try {
      // 把主题名字写进 localStorage，下次打开网页还能记住
      localStorage.setItem(STORAGE_KEY, next)
    } catch {
      // 无痕模式可能不让存数据，安静忽略就好
    }
  }

  // 网页刚打开时初始化主题：优先用上次存的，否则跟着系统走
  function init() {
    // 尝试读取浏览器里存过的主题设置
    try {
      // 从本地存储翻出上次保存的主题名字
      const saved = localStorage.getItem(STORAGE_KEY) as ThemeMode | null
      // 如果确实存过白天或黑夜，就直接用它
      if (saved === 'light' || saved === 'dark') {
        // 应用保存好的主题
        applyTheme(saved)
        // 初始化完成，直接结束
        return
      }
      // 如果没存过，就看看电脑或手机系统是不是开了深色模式
      if (typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches) {
        // 系统是深色，网页也跟着切到黑夜模式
        applyTheme('dark')
        // 初始化完成，直接结束
        return
      }
    } catch {
      // 读取失败就跳过，用后面的默认值
    }
    // 都没命中时，默认使用清爽的白天模式
    applyTheme('light')
  }

  // 一键在白天和黑夜之间来回切换
  function toggle() {
    // 现在是黑夜就换白天，现在是白天就换黑夜
    applyTheme(mode.value === 'dark' ? 'light' : 'dark')
  }

  // 把状态和按钮方法交出去，让所有页面都能调用
  return {
    mode,
    init,
    applyTheme,
    toggle
  }
})
