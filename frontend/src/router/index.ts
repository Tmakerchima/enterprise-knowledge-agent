// 引入 Vue 路由工具、登录状态管家和带侧边栏的主壳子组件
import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import AppShell from '@/components/AppShell.vue'

// 整张网站的“地铁线路图”：定义每个网址该打开哪个页面
const routes: RouteRecordRaw[] = [
  // 首页：对外展示的产品介绍落地页（不用登录也能看）
  {
    path: '/',
    name: 'Landing',
    // 按需懒加载落地页，打开首页更轻快
    component: () => import('@/views/LandingView.vue'),
    meta: { public: true, title: 'Enterprise Knowledge Agent' }
  },
  // 登录与注册页（只给还没登录的访客看）
  {
    path: '/auth',
    name: 'Auth',
    // 按需懒加载登录注册页面
    component: () => import('@/views/AuthView.vue'),
    meta: { public: true, guestOnly: true, title: '登录与注册' }
  },
  // 登录后才能进入的工作台区域，统一包在 AppShell 侧边栏框架里
  {
    path: '/',
    component: AppShell,
    // 标记这里面的所有子页面都需要先登录
    meta: { requiresAuth: true },
    children: [
      // 概览仪表盘页
      {
        path: 'dashboard',
        name: 'Dashboard',
        // 按需加载总览页
        component: () => import('@/views/DashboardView.vue'),
        meta: {
          title: '企业知识库概览',
          subtitle: '文档索引状态、检索性能、Token 成本与人工审批中心'
        }
      },
      // AI 问答对话页（后面的 conversationId 可选，用来直达某段历史聊天）
      {
        path: 'chat/:conversationId?',
        name: 'Chat',
        // 按需加载聊天页
        component: () => import('@/views/ChatView.vue'),
        meta: {
          title: 'AI 知识问答 Agent',
          subtitle: '流式多轮对话 · 原文引用溯源 · 状态机执行轨迹 · 人工审批门控'
        }
      },
      // 混合检索实验室页
      {
        path: 'knowledge',
        name: 'Knowledge',
        // 按需加载知识检索页
        component: () => import('@/views/KnowledgeView.vue'),
        meta: {
          title: '混合检索实验室',
          subtitle: '测试 Hybrid / Vector / Keyword RRF 排序并浏览文档切片'
        }
      },
      // 企业文档上传与管理页
      {
        path: 'documents',
        name: 'Documents',
        // 按需加载文档管理页
        component: () => import('@/views/DocumentsView.vue'),
        meta: {
          title: '企业文档管理',
          subtitle: '上传 PDF / DOCX / Markdown / TXT，配置分类与 RBAC 访问密级'
        }
      },
      // 历史对话、检索日志和 Agent 轨迹审计页
      {
        path: 'history',
        name: 'History',
        // 按需加载历史审计页
        component: () => import('@/views/HistoryView.vue'),
        meta: {
          title: '历史记录与审计日志',
          subtitle: '浏览对话历史、RAG 检索审计日志及 Agent 状态机运行轨迹'
        }
      },
      // 工作区成员、权限和系统设置页
      {
        path: 'settings',
        name: 'Settings',
        // 按需加载系统设置页
        component: () => import('@/views/SettingsView.vue'),
        meta: {
          title: '工作区与权限设置',
          subtitle: '成员角色与部门权限管理、AI 与向量引擎状态监控'
        }
      }
    ]
  },
  // 兜底规则：用户输错不存在的网址时，自动带回首页
  {
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

// 创建浏览器历史模式的路由器，网址干干净净没有 # 号
export const router = createRouter({
  history: createWebHistory(),
  routes
})

// 路由“检票门卫”：每次切换页面前先检查用户有没有登录通行证
router.beforeEach(async (to) => {
  // 拿到全局登录状态管家
  const auth = useAuthStore()
  // 如果还没从本地缓存恢复过登录态，先初始化一次
  if (!auth.initialized) {
    // 等待登录状态检查完成
    await auth.init()
  }

  // 如果目标页面需要登录但用户还没登录，先拦下来送去登录页
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    // 顺手记住本来想去的地址，登完后能跳回来
    return {
      path: '/auth',
      query: { redirect: to.fullPath }
    }
  }

  // 如果已经登录了还往登录页跑，直接送去工作台总览页
  if (to.meta.guestOnly && auth.isAuthenticated) {
    // 跳转到总览页面
    return { path: '/dashboard' }
  }

  // 检票通过，放行进入目标页面
  return true
})

// 默认导出路由器，供 main.ts 挂载到整个应用
export default router
