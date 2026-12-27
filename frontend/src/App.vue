<script setup lang="ts">
// 引入 Vue 的“页面挂载完成后执行”钩子
import { onMounted } from 'vue'
// 引入控制浅色/深色主题的全局状态仓库
import { useThemeStore } from '@/stores/theme'
// 引入右上角轻提示气泡组件
import ToastContainer from '@/components/ToastContainer.vue'

// 拿到主题仓库实例
const theme = useThemeStore()

// 页面刚打开时，恢复用户上次保存的浅色或深色主题
onMounted(() => {
  // 初始化主题设置
  theme.init()
})
</script>

<template>
  <!-- 路由出口：根据当前网址把对应页面渲染到这里 -->
  <RouterView />
  <!-- 全局提示气泡容器：随时弹出成功或错误小提示 -->
  <ToastContainer />
</template>
