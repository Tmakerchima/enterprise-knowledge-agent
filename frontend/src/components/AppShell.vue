<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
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
  Activity,
  Globe,
  Building2
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { departmentLabel } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const theme = useThemeStore()

const collapsed = ref(false)
const mobileOpen = ref(false)

const navItems = [
  { name: 'Dashboard', label: '概览仪表盘', to: '/dashboard', icon: LayoutDashboard },
  { name: 'Chat', label: 'AI 知识对话', to: '/chat', icon: MessageSquareText },
  { name: 'Knowledge', label: '混合检索实验室', to: '/knowledge', icon: SearchCheck },
  { name: 'Documents', label: '企业文档管理', to: '/documents', icon: FileText },
  { name: 'History', label: '历史与审计日志', to: '/history', icon: History },
  { name: 'Settings', label: '工作区与权限设置', to: '/settings', icon: Settings }
]

const currentTitle = computed(() => (route.meta.title as string) || 'Enterprise Knowledge Agent')
const currentSubtitle = computed(() => (route.meta.subtitle as string) || '')

function isActive(to: string) {
  return route.path === to || route.path.startsWith(`${to}/`)
}

function handleLogout() {
  auth.logout()
  void router.push('/auth')
}

onMounted(() => {
  void auth.fetchHealth()
})
</script>

<template>
  <div class="flex h-screen overflow-hidden bg-slate-50/70 dark:bg-[#0b0d12]">
    <!-- Mobile backdrop -->
    <div
      v-if="mobileOpen"
      class="fixed inset-0 z-30 bg-slate-950/50 backdrop-blur-xs lg:hidden"
      @click="mobileOpen = false"
    />

    <!-- Left Navigation Sidebar -->
    <aside
      class="fixed inset-y-0 left-0 z-40 flex flex-col border-r border-slate-200/90 bg-white transition-all duration-200 dark:border-slate-800/90 dark:bg-[#0f1219] lg:static"
      :class="[
        collapsed ? 'w-[68px]' : 'w-64',
        mobileOpen ? 'translate-x-0' : '-translate-x-full lg:translate-x-0'
      ]"
    >
      <!-- Brand + Collapse -->
      <div
        class="flex h-14 items-center justify-between border-b border-slate-200/80 px-3 dark:border-slate-800/80"
      >
        <RouterLink to="/dashboard" class="flex min-w-0 items-center gap-2.5">
          <div
            class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-gradient-to-br from-indigo-600 to-violet-600 text-white shadow-subtle"
          >
            <Sparkles class="h-4 w-4" />
          </div>
          <div v-if="!collapsed" class="min-w-0">
            <p class="truncate text-sm font-semibold tracking-tight text-slate-900 dark:text-white">
              Knowledge Agent
            </p>
            <p class="truncate text-[11px] text-slate-500 dark:text-slate-400">
              {{ auth.workspace?.name || 'Enterprise Workspace' }}
            </p>
          </div>
        </RouterLink>

        <button
          type="button"
          class="hidden rounded-md p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800 dark:hover:text-slate-200 lg:inline-flex"
          :title="collapsed ? '展开侧边栏' : '收起侧边栏'"
          @click="collapsed = !collapsed"
        >
          <PanelLeftOpen v-if="collapsed" class="h-4 w-4" />
          <PanelLeftClose v-else class="h-4 w-4" />
        </button>

        <button
          type="button"
          class="rounded-md p-1 text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 lg:hidden"
          @click="mobileOpen = false"
        >
          <X class="h-4 w-4" />
        </button>
      </div>

      <!-- Nav Links -->
      <nav class="flex-1 space-y-1 overflow-y-auto px-2.5 py-3">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="group flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-sm font-medium transition-colors"
          :class="
            isActive(item.to)
              ? 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300'
              : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800/70 dark:hover:text-slate-100'
          "
          :title="collapsed ? item.label : undefined"
          @click="mobileOpen = false"
        >
          <component
            :is="item.icon"
            class="h-4 w-4 shrink-0"
            :class="
              isActive(item.to)
                ? 'text-indigo-600 dark:text-indigo-400'
                : 'text-slate-400 group-hover:text-slate-600 dark:group-hover:text-slate-300'
            "
          />
          <span v-if="!collapsed" class="truncate">{{ item.label }}</span>
        </RouterLink>
      </nav>

      <!-- User Profile + Theme + Logout -->
      <div class="border-t border-slate-200/80 p-2.5 dark:border-slate-800/80">
        <div
          v-if="!collapsed && auth.user"
          class="mb-2 rounded-lg bg-slate-50 px-2.5 py-2 dark:bg-[#141822]"
        >
          <div class="flex items-center justify-between gap-2">
            <p class="truncate text-xs font-semibold text-slate-900 dark:text-slate-100">
              {{ auth.user.fullName }}
            </p>
            <span
              class="shrink-0 rounded px-1.5 py-0.5 font-mono text-[10px] font-semibold"
              :class="
                auth.isGlobalAdmin
                  ? 'bg-gradient-to-r from-violet-100 to-amber-100 text-violet-800 dark:from-violet-500/25 dark:to-amber-500/20 dark:text-amber-200'
                  : auth.user.role === 'ADMIN'
                    ? 'bg-indigo-100 text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300'
                    : 'bg-slate-200 text-slate-700 dark:bg-slate-700 dark:text-slate-300'
              "
            >
              {{ auth.user.role }}
            </span>
          </div>
          <p class="mt-0.5 truncate text-[11px] text-slate-500 dark:text-slate-400">
            {{ departmentLabel(auth.user.department) }} · {{ auth.user.email }}
          </p>
          <div class="mt-1.5">
            <span
              v-if="auth.isGlobalAdmin"
              class="inline-flex items-center gap-1 rounded-md bg-violet-50 px-1.5 py-0.5 text-[10px] font-semibold text-violet-700 ring-1 ring-inset ring-violet-500/25 dark:bg-violet-500/15 dark:text-violet-300"
              data-testid="scope-pill-global"
            >
              <Globe class="h-3 w-3" />
              全球管理员 · 全租户视角
            </span>
            <span
              v-else
              class="inline-flex items-center gap-1 rounded-md bg-slate-200/70 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300"
              data-testid="scope-pill-tenant"
            >
              <Building2 class="h-3 w-3" />
              独立企业租户
            </span>
          </div>
        </div>

        <div class="flex items-center gap-1" :class="collapsed ? 'flex-col' : 'justify-between'">
          <button
            type="button"
            class="btn-ghost flex-1 justify-center text-xs"
            :title="theme.mode === 'dark' ? '切换浅色模式' : '切换深色模式'"
            @click="theme.toggle()"
          >
            <Sun v-if="theme.mode === 'dark'" class="h-4 w-4 text-amber-400" />
            <Moon v-else class="h-4 w-4" />
            <span v-if="!collapsed">{{ theme.mode === 'dark' ? '浅色主题' : '深色主题' }}</span>
          </button>
          <button
            type="button"
            class="btn-ghost text-xs text-rose-600 hover:bg-rose-50 hover:text-rose-700 dark:text-rose-400 dark:hover:bg-rose-950/50"
            title="退出登录"
            @click="handleLogout"
          >
            <LogOut class="h-4 w-4" />
            <span v-if="!collapsed">退出</span>
          </button>
        </div>
      </div>
    </aside>

    <!-- Main Column -->
    <div class="flex min-w-0 flex-1 flex-col overflow-hidden">
      <!-- Top Status Header -->
      <header
        class="flex h-14 shrink-0 items-center justify-between gap-3 border-b border-slate-200/90 bg-white/85 px-4 backdrop-blur dark:border-slate-800/90 dark:bg-[#0f1219]/85"
      >
        <div class="flex min-w-0 items-center gap-3">
          <button
            type="button"
            class="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 lg:hidden"
            @click="mobileOpen = true"
          >
            <Menu class="h-5 w-5" />
          </button>
          <div class="min-w-0">
            <h1 class="truncate text-sm font-semibold text-slate-900 dark:text-white">
              {{ currentTitle }}
            </h1>
            <p v-if="currentSubtitle" class="hidden truncate text-xs text-slate-500 dark:text-slate-400 sm:block">
              {{ currentSubtitle }}
            </p>
          </div>
        </div>

        <div class="flex items-center gap-2.5">
          <!-- Scope indicator pill -->
          <div
            v-if="auth.isGlobalAdmin"
            class="hidden items-center gap-1.5 rounded-full border border-violet-300/80 bg-gradient-to-r from-violet-50 to-amber-50 px-3 py-1 text-[11px] font-semibold text-violet-800 dark:border-violet-500/35 dark:from-violet-500/15 dark:to-amber-500/10 dark:text-amber-200 sm:flex"
          >
            <Globe class="h-3.5 w-3.5 text-violet-600 dark:text-violet-300" />
            <span>全球管理员 · 全租户视角</span>
          </div>
          <div
            v-else
            class="hidden items-center gap-1.5 rounded-full border border-slate-200 bg-slate-50 px-3 py-1 text-[11px] font-medium text-slate-600 dark:border-slate-800 dark:bg-[#141822] dark:text-slate-300 sm:flex"
          >
            <Building2 class="h-3.5 w-3.5 text-slate-400" />
            <span class="max-w-[160px] truncate">{{ auth.workspace?.name || '独立企业租户' }}</span>
          </div>

          <!-- Live Backend Health Pill -->
          <div
            class="hidden items-center gap-2 rounded-full border border-slate-200 bg-slate-50 px-3 py-1 text-xs dark:border-slate-800 dark:bg-[#141822] md:flex"
            :title="auth.health ? `DB: ${auth.health.database}` : '正在检测后端连接'"
          >
            <span
              class="h-2 w-2 rounded-full"
              :class="auth.health?.status === 'UP' ? 'bg-emerald-500' : 'bg-amber-400 animate-pulse'"
            />
            <Activity class="h-3.5 w-3.5 text-slate-400" />
            <span class="font-mono text-[11px] text-slate-600 dark:text-slate-300">
              {{
                auth.health
                  ? `${auth.health.aiConfigured && auth.health.chatModel ? auth.health.chatModel : auth.health.aiProvider} · ${auth.health.vectorStoreMode}`
                  : 'Connecting API...'
              }}
            </span>
          </div>

          <RouterLink
            v-if="!route.path.startsWith('/chat')"
            to="/chat"
            class="btn-primary !py-1.5 text-xs"
          >
            <MessageSquareText class="h-3.5 w-3.5" />
            开始提问
          </RouterLink>
        </div>
      </header>

      <!-- Active View -->
      <main class="min-h-0 flex-1 overflow-y-auto">
        <RouterView />
      </main>
    </div>
  </div>
</template>
