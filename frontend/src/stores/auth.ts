import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { configureApiAuth } from '@/api/client'
import { authApi, healthApi, workspaceApi } from '@/api/endpoints'
import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'
import type {
  DemoStatusResponse,
  HealthResponse,
  LoginRequest,
  RegisterRequest,
  UserProfile,
  WorkspaceSummary
} from '@/types/api'

const TOKEN_KEY = 'eka_access_token'
const USER_KEY = 'eka_user_cache'
const WORKSPACE_KEY = 'eka_workspace_cache'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(null)
  const user = ref<UserProfile | null>(null)
  const workspace = ref<WorkspaceSummary | null>(null)
  const workspaces = ref<WorkspaceSummary[]>([])
  const demoStatus = ref<DemoStatusResponse | null>(null)
  const health = ref<HealthResponse | null>(null)
  const initialized = ref(false)
  const loading = ref(false)

  const isAuthenticated = computed(() => Boolean(token.value && user.value))
  const isGlobalAdmin = computed(() => user.value?.role === 'GLOBAL_ADMIN')
  const isAdmin = computed(
    () => user.value?.role === 'ADMIN' || user.value?.role === 'GLOBAL_ADMIN'
  )
  const isFinanceOrAdmin = computed(
    () => isAdmin.value || user.value?.department === 'FINANCE'
  )

  function persistSession(
    nextToken: string | null,
    nextUser: UserProfile | null,
    nextWorkspace?: WorkspaceSummary | null
  ) {
    token.value = nextToken
    user.value = nextUser
    if (nextWorkspace !== undefined) {
      workspace.value = nextWorkspace
    }
    try {
      if (nextToken) {
        localStorage.setItem(TOKEN_KEY, nextToken)
      } else {
        localStorage.removeItem(TOKEN_KEY)
      }
      if (nextUser) {
        localStorage.setItem(USER_KEY, JSON.stringify(nextUser))
      } else {
        localStorage.removeItem(USER_KEY)
      }
      if (workspace.value) {
        localStorage.setItem(WORKSPACE_KEY, JSON.stringify(workspace.value))
      } else {
        localStorage.removeItem(WORKSPACE_KEY)
      }
    } catch {
      // ignore storage errors
    }
  }

  function clearWorkspaceStores() {
    workspaces.value = []
    useChatStore().reset()
    useDocumentsStore().reset()
  }

  function logout() {
    clearWorkspaceStores()
    persistSession(null, null, null)
  }

  async function init() {
    if (initialized.value) return
    configureApiAuth(
      () => token.value,
      () => {
        logout()
      }
    )

    try {
      const savedToken = localStorage.getItem(TOKEN_KEY)
      const savedUser = localStorage.getItem(USER_KEY)
      const savedWorkspace = localStorage.getItem(WORKSPACE_KEY)
      if (savedToken) {
        token.value = savedToken
        if (savedUser) {
          try {
            user.value = JSON.parse(savedUser) as UserProfile
          } catch {
            user.value = null
          }
        }
        if (savedWorkspace) {
          try {
            workspace.value = JSON.parse(savedWorkspace) as WorkspaceSummary
          } catch {
            workspace.value = null
          }
        }
        try {
          const me = await authApi.me()
          persistSession(savedToken, me.user, me.workspace)
        } catch {
          logout()
        }
      }
    } catch {
      logout()
    } finally {
      initialized.value = true
    }
  }

  async function login(payload: LoginRequest) {
    loading.value = true
    try {
      const res = await authApi.login(payload)
      clearWorkspaceStores()
      persistSession(res.accessToken, res.user, res.workspace)
      return res
    } finally {
      loading.value = false
    }
  }

  async function register(payload: RegisterRequest) {
    loading.value = true
    try {
      const res = await authApi.register(payload)
      clearWorkspaceStores()
      persistSession(res.accessToken, res.user, res.workspace)
      return res
    } finally {
      loading.value = false
    }
  }

  async function fetchWorkspaces() {
    try {
      workspaces.value = await workspaceApi.listWorkspaces()
      return workspaces.value
    } catch {
      return workspaces.value
    }
  }

  async function fetchDemoStatus() {
    try {
      demoStatus.value = await authApi.demoStatus()
      return demoStatus.value
    } catch {
      demoStatus.value = { enabled: false }
      return demoStatus.value
    }
  }

  async function fetchHealth() {
    try {
      health.value = await healthApi.getHealth()
      return health.value
    } catch {
      health.value = null
      return null
    }
  }

  return {
    token,
    user,
    workspace,
    workspaces,
    demoStatus,
    health,
    initialized,
    loading,
    isAuthenticated,
    isGlobalAdmin,
    isAdmin,
    isFinanceOrAdmin,
    init,
    login,
    register,
    logout,
    fetchWorkspaces,
    fetchDemoStatus,
    fetchHealth,
    persistSession
  }
})
