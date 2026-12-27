// 引入 Vue 启动工具、Pinia 全局数据管家、主界面、页面路由和全局样式
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import './style.css'

// 用 App 组件搭起整个网页应用
const app = createApp(App)
// 创建一个全局“记忆本”（Pinia），让所有页面共享数据
const pinia = createPinia()

// 把数据管家装进应用里
app.use(pinia)
// 把页面导航地图装进应用里
app.use(router)
// 把应用挂载到网页的 #app 盒子上正式启动
app.mount('#app')
