<script setup lang="ts">
// 引入 Vue 的计算属性、挂载钩子和响应式变量
import { computed, onMounted, ref } from 'vue'
// 引入路由读取和页面跳转工具
import { useRoute, useRouter } from 'vue-router'
// 引入侧边栏与顶栏用到的简洁线性图标
import {
  LayoutDashboard,
  MessageSquareText,
  SearchCheck,
  FileText,
  History,
  Settings,
  Sun,
  Moon,
  LogOut,
  PanelLeftClose,
  PanelLeftOpen,
  Menu,
  X,
  Sparkles,
  Globe,
  Building2
} from 'lucide-vue-next'
// 引入登录用户与后端健康状态仓库
import { useAuthStore } from '@/stores/auth'
// 引入浅色/深色主题切换仓库
import { useThemeStore } from '@/stores/theme'
// 引入部门英文转中文工具
import { departmentLabel } from '@/utils/format'

// 读取当前所在页面路由信息
const route = useRoute()
// 拿到路由跳转遥控器
const router = useRouter()
// 拿到登录态与工作区仓库
const auth = useAuthStore()
// 拿到主题控制仓库
const theme = useThemeStore()

// 桌面端左侧栏是否折叠成极窄图标条
const collapsed = ref(false)
// 手机端左侧导航抽屉是否打开
const mobileOpen = ref(false)

// 左侧导航菜单项：采用简短清晰的 2–4 字标签，减少阅读负担
const navItems = [
  // 总览仪表盘入口
  { name: 'Dashboard', label: '总览', to: '/dashboard', icon: LayoutDashboard },
  // AI 知识问答对话入口
  { name: 'Chat', label: 'AI 对话', to: '/chat', icon: MessageSquareText },
  // 混合检索实验室入口
  { name: 'Knowledge', label: '知识检索', to: '/knowledge', icon: SearchCheck },
  // 企业文档管理库入口
  { name: 'Documents', label: '文档库', to: '/documents', icon: FileText },
  // 对话历史与审计日志入口
  { name: 'History', label: '历史日志', to: '/history', icon: History },
  // 工作区与成员设置入口
  { name: 'Settings', label: '系统设置', to: '/settings', icon: Settings }
]

// 顶部栏只展示当前页面简洁标题，去掉多余干扰副标题
const currentTitle = computed(() => (route.meta.title as string) || 'Knowledge Agent')

// 计算顶栏安静展示的模型与向量库简称（例如 deepseek-flash · pgvector）
const modelStatusLabel = computed(() => {
  // 还没拿到健康检查结果时显示连接中
  if (!auth.health) return '连接中...'
  // 已配置真实大模型时优先显示具体模型名
  const modelOrProvider =
    auth.health.aiConfigured && auth.health.chatModel
      ? auth.health.chatModel
      : auth.health.aiProvider
  // 拼上向量引擎模式返回
  return `${modelOrProvider} · ${auth.health.vectorStoreMode}`
})

// 判断某个菜单项对应的路由是否正是当前所在页面
function isActive(to: string) {
  return route.path === to || route.path.startsWith(`${to}/`)
}

// 退出登录：清空登录凭据并送回登录页
function handleLogout() {
  // 清理内存和本地存储里的账号与缓存
  auth.logout()
  // 跳转到登录界面
  void router.push('/auth')
}

// 页面框架挂载后检查一次后端健康和模型信息
onMounted(() => {
  void auth.fetchHealth()
})
</script>

<template>
  <!-- 整页全屏外壳：柔和底色、左右分栏、安静低噪 -->
  <div class="flex h-screen overflow-hidden bg-[#fafbfc] dark:bg-[#0d1017]">
    <!-- 手机端展开侧边栏时的半透明遮罩层 -->
    <div
      v-if="mobileOpen"
      class="fixed inset-0 z-30 bg-slate-950/40 backdrop-blur-xs lg:hidden"
      @click="mobileOpen = false"
    />

    <!-- 安静修长的左侧主导航栏 -->
    <aside
      class="fixed inset-y-0 left-0 z-40 flex flex-col border-r border-slate-200/75 bg-white transition-all duration-200 dark:border-slate-800/80 dark:bg-[#111520] lg:static"
      :class="[
        collapsed ? 'w-[66px]' : 'w-56',
        mobileOpen ? 'translate-x-0' : '-translate-x-full lg:translate-x-0'
      ]"
    >
      <!-- 侧边栏顶部：简洁 Logo 与折叠开关 -->
      <div
        class="flex h-14 items-center justify-between border-b border-slate-200/65 px-3 dark:border-slate-800/75"
      >
        <!-- 点击 Logo 回到总览页 -->
        <RouterLink to="/dashboard" class="flex min-w-0 items-center gap-2.5">
          <!-- 单一靛蓝品牌小图标 -->
          <div
            class="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-indigo-600 text-white dark:bg-indigo-500"
          >
            <Sparkles class="h-4 w-4" />
          </div>
          <!-- 展开态时显示简洁产品名与工作区名 -->
          <div v-if="!collapsed" class="min-w-0">
            <p class="truncate text-sm font-semibold tracking-tight text-slate-900 dark:text-white">
              Knowledge Agent
            </p>
            <p class="truncate text-[11px] text-slate-400 dark:text-slate-500">
              {{ auth.workspace?.name || 'Enterprise' }}
            </p>
          </div>
        </RouterLink>

        <!-- 桌面端折叠/展开侧边栏按钮 -->
        <button
          type="button"
          class="hidden rounded-lg p-1 text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800 dark:hover:text-slate-200 lg:inline-flex"
          :title="collapsed ? '展开侧边栏' : '收起侧边栏'"
          @click="collapsed = !collapsed"
        >
          <PanelLeftOpen v-if="collapsed" class="h-4 w-4" />
          <PanelLeftClose v-else class="h-4 w-4" />
        </button>

        <!-- 手机端关闭导航抽屉按钮 -->
        <button
          type="button"
          class="rounded-lg p-1 text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 lg:hidden"
          @click="mobileOpen = false"
        >
          <X class="h-4 w-4" />
        </button>
      </div>

      <!-- 中部主导航列表：留白充裕，当前页使用温和靛蓝轻底 -->
      <nav class="flex-1 space-y-1 overflow-y-auto px-2.5 py-4">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="group flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-sm font-medium transition-colors"
          :class="
            isActive(item.to)
              ? 'bg-indigo-50/90 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
              : 'text-slate-500 hover:bg-slate-100/80 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800/60 dark:hover:text-slate-100'
          "
          :title="collapsed ? item.label : undefined"
          @click="mobileOpen = false"
        >
          <!-- 菜单线性小图标 -->
          <component
            :is="item.icon"
            class="h-4 w-4 shrink-0"
            :class="
              isActive(item.to)
                ? 'text-indigo-600 dark:text-indigo-400'
                : 'text-slate-400 group-hover:text-slate-600 dark:group-hover:text-slate-300'
            "
          />
          <!-- 简短清晰的导航名称 -->
          <span v-if="!collapsed" class="truncate">{{ item.label }}</span>
        </RouterLink>
      </nav>

      <!-- 侧边栏底部：安静的用户信息卡 + 主题切换 + 退出按钮 -->
      <div class="border-t border-slate-200/65 p-2.5 dark:border-slate-800/75">
        <!-- 展开态展示当前登录账号与租户视角小标签 -->
        <div
          v-if="!collapsed && auth.user"
          class="mb-2 rounded-xl bg-slate-50/90 px-2.5 py-2 dark:bg-[#161b28]"
        >
          <div class="flex items-center justify-between gap-2">
            <!-- 用户姓名 -->
            <p class="truncate text-xs font-semibold text-slate-800 dark:text-slate-100">
              {{ auth.user.fullName }}
            </p>
            <!-- 简洁角色短标 -->
            <span
              class="shrink-0 rounded-md px-1.5 py-0.5 font-mono text-[10px] font-semibold"
              :class="
                auth.isGlobalAdmin
                  ? 'bg-violet-600 text-white dark:bg-violet-500'
                  : auth.user.role === 'ADMIN'
                    ? 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300'
                    : 'bg-slate-200/80 text-slate-600 dark:bg-slate-700 dark:text-slate-300'
              "
            >
              {{ auth.user.role }}
            </span>
          </div>
          <!-- 所属部门简称 -->
          <p class="mt-0.5 truncate text-[11px] text-slate-400 dark:text-slate-500">
            {{ departmentLabel(auth.user.department) }}
          </p>
          <!-- 全球管理员或独立租户身份小条 -->
          <div class="mt-1.5">
            <span
              v-if="auth.isGlobalAdmin"
              class="inline-flex items-center gap-1 text-[10px] font-medium text-violet-700 dark:text-violet-300"
              data-testid="scope-pill-global"
            >
              <Globe class="h-3 w-3" />
              全球管理员 · 全租户视角
            </span>
            <span
              v-else
              class="inline-flex items-center gap-1 text-[10px] font-medium text-slate-500 dark:text-slate-400"
              data-testid="scope-pill-tenant"
            >
              <Building2 class="h-3 w-3" />
              独立企业租户
            </span>
          </div>
        </div>

        <!-- 底部操作行：浅深色切换和退出登录 -->
        <div class="flex items-center gap-1" :class="collapsed ? 'flex-col' : 'justify-between'">
          <!-- 主题切换按钮 -->
          <button
            type="button"
            class="btn-ghost flex-1 justify-center text-xs"
            :title="theme.mode === 'dark' ? '切换浅色模式' : '切换深色模式'"
            @click="theme.toggle()"
          >
            <Sun v-if="theme.mode === 'dark'" class="h-4 w-4 text-amber-400" />
            <Moon v-else class="h-4 w-4" />
            <span v-if="!collapsed">{{ theme.mode === 'dark' ? '浅色' : '深色' }}</span>
          </button>
          <!-- 退出登录按钮 -->
          <button
            type="button"
            class="btn-ghost text-xs text-slate-500 hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/40 dark:hover:text-rose-400"
            title="退出登录"
            @click="handleLogout"
          >
            <LogOut class="h-4 w-4" />
            <span v-if="!collapsed">退出</span>
          </button>
        </div>
      </div>
    </aside>

    <!-- 右侧主工作区域：极简顶栏 + 页面主内容 -->
    <div class="flex min-w-0 flex-1 flex-col overflow-hidden">
      <!-- 极简顶部状态栏：只保留当前标题、安静的模型小圆点与简洁身份胶囊 -->
      <header
        class="flex h-14 shrink-0 items-center justify-between gap-3 border-b border-slate-200/75 bg-white/85 px-5 backdrop-blur dark:border-slate-800/80 dark:bg-[#111520]/85"
      >
        <!-- 左侧：手机端菜单按钮 + 当前页面标题 -->
        <div class="flex min-w-0 items-center gap-3">
          <button
            type="button"
            class="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 lg:hidden"
            @click="mobileOpen = true"
          >
            <Menu class="h-5 w-5" />
          </button>
          <h1 class="truncate text-sm font-semibold tracking-tight text-slate-900 dark:text-white">
            {{ currentTitle }}
          </h1>
        </div>

        <!-- 右侧：单一安静的模型健康圆点 + 简洁角色/租户胶囊 -->
        <div class="flex items-center gap-2.5">
          <!-- 模型与向量引擎安静状态胶囊 -->
          <div
            class="hidden items-center gap-2 rounded-full border border-slate-200/80 bg-[#fafbfc] px-3 py-1 text-xs dark:border-slate-800 dark:bg-[#161b28] md:flex"
            :title="auth.health ? `DB: ${auth.health.database}` : '正在检测后端连接'"
          >
            <!-- 在线小绿点，未连上时温和闪烁 -->
            <span
              class="h-1.5 w-1.5 rounded-full"
              :class="auth.health?.status === 'UP' ? 'bg-emerald-500' : 'bg-amber-400 animate-pulse'"
            />
            <span class="font-mono text-[11px] text-slate-500 dark:text-slate-400">
              {{ modelStatusLabel }}
            </span>
          </div>

          <!-- 极简角色或租户胶囊 -->
          <span
            v-if="auth.isGlobalAdmin"
            class="hidden items-center gap-1.5 rounded-full bg-violet-600 px-2.5 py-1 text-[11px] font-medium text-white dark:bg-violet-500 sm:inline-flex"
          >
            <Globe class="h-3 w-3" />
            全球管理员
          </span>
          <span
            v-else
            class="hidden max-w-[160px] items-center gap-1.5 truncate rounded-full border border-slate-200/80 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-600 dark:border-slate-800 dark:bg-[#161b28] dark:text-slate-300 sm:inline-flex"
          >
            <Building2 class="h-3 w-3 shrink-0 text-slate-400" />
            <span class="truncate">{{ auth.workspace?.name || '企业租户' }}</span>
          </span>
        </div>
      </header>

      <!-- 主内容滚动区：由 Vue Router 渲染具体页面 -->
      <main class="min-h-0 flex-1 overflow-y-auto">
        <RouterView />
      </main>
    </div>
  </div>
</template>
