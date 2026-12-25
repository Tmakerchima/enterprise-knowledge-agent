import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import AppShell from '@/components/AppShell.vue'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'Landing',
    component: () => import('@/views/LandingView.vue'),
    meta: { public: true, title: 'Enterprise Knowledge Agent' }
  },
  {
    path: '/auth',
    name: 'Auth',
    component: () => import('@/views/AuthView.vue'),
    meta: { public: true, guestOnly: true, title: '登录与注册' }
  },
  {
    path: '/',
    component: AppShell,
    meta: { requiresAuth: true },
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: {
          title: '企业知识库概览',
          subtitle: '文档索引状态、检索性能、Token 成本与人工审批中心'
        }
      },
      {
        path: 'chat/:conversationId?',
        name: 'Chat',
        component: () => import('@/views/ChatView.vue'),
        meta: {
          title: 'AI 知识问答 Agent',
          subtitle: '流式多轮对话 · 原文引用溯源 · 状态机执行轨迹 · 人工审批门控'
        }
      },
      {
        path: 'knowledge',
        name: 'Knowledge',
        component: () => import('@/views/KnowledgeView.vue'),
        meta: {
          title: '混合检索实验室',
          subtitle: '测试 Hybrid / Vector / Keyword RRF 排序并浏览文档切片'
        }
      },
      {
        path: 'documents',
        name: 'Documents',
        component: () => import('@/views/DocumentsView.vue'),
        meta: {
          title: '企业文档管理',
          subtitle: '上传 PDF / DOCX / Markdown / TXT，配置分类与 RBAC 访问密级'
        }
      },
      {
        path: 'history',
        name: 'History',
        component: () => import('@/views/HistoryView.vue'),
        meta: {
          title: '历史记录与审计日志',
          subtitle: '浏览对话历史、RAG 检索审计日志及 Agent 状态机运行轨迹'
        }
      },
      {
        path: 'settings',
        name: 'Settings',
        component: () => import('@/views/SettingsView.vue'),
        meta: {
          title: '工作区与权限设置',
          subtitle: '成员角色与部门权限管理、AI 与向量引擎状态监控'
        }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

export const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.initialized) {
    await auth.init()
  }

  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return {
      path: '/auth',
      query: { redirect: to.fullPath }
    }
  }

  if (to.meta.guestOnly && auth.isAuthenticated) {
    return { path: '/dashboard' }
  }

  return true
})

export default router
