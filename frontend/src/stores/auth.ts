// 引入 Pinia 状态管家、Vue 响应式工具、网络认证钩子、后端接口和另外两个需要联动的仓库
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

// 存在浏览器本地抽屉里的 JWT 通行证键名
const TOKEN_KEY = 'eka_access_token'
// 存在浏览器本地抽屉里的当前用户信息键名
const USER_KEY = 'eka_user_cache'
// 存在浏览器本地抽屉里的当前公司工作区信息键名
const WORKSPACE_KEY = 'eka_workspace_cache'

// 定义全站“门卫兼身份管家”仓库：管登录、登出、角色权限和当前公司信息
export const useAuthStore = defineStore('auth', () => {
  // 当前登录后的 JWT 数字通行证（没登录时是 null）
  const token = ref<string | null>(null)
  // 当前登录人的档案（姓名、邮箱、角色、部门）
  const user = ref<UserProfile | null>(null)
  // 当前所属的公司工作区摘要
  const workspace = ref<WorkspaceSummary | null>(null)
  // 当前账号能访问的所有公司列表（全球管理员可看到全部公司）
  const workspaces = ref<WorkspaceSummary[]>([])
  // 演示体验账号的开启状态和一键填充列表
  const demoStatus = ref<DemoStatusResponse | null>(null)
  // 后端服务、数据库与 AI 引擎的健康体检报告
  const health = ref<HealthResponse | null>(null)
  // 标记刚打开网页时的“查缓存恢复登录”有没有做完
  const initialized = ref(false)
  // 登录或注册按钮是否正在转圈等待后端回信
  const loading = ref(false)

  // 自动计算：只有通行证和用户信息都在，才算真正已登录
  const isAuthenticated = computed(() => Boolean(token.value && user.value))
  // 自动计算：当前用户是不是能管全园区的“全球管理员”
  const isGlobalAdmin = computed(() => user.value?.role === 'GLOBAL_ADMIN')
  // 自动计算：是不是本公司管理员或全球管理员
  const isAdmin = computed(
    () => user.value?.role === 'ADMIN' || user.value?.role === 'GLOBAL_ADMIN'
  )
  // 自动计算：是不是管理员或财务部员工（用来判断能否看财务密级文档）
  const isFinanceOrAdmin = computed(
    () => isAdmin.value || user.value?.department === 'FINANCE'
  )

  // 把最新的通行证、用户和公司信息同步写进内存与浏览器本地存储
  function persistSession(
    nextToken: string | null,
    nextUser: UserProfile | null,
    nextWorkspace?: WorkspaceSummary | null
  ) {
    // 更新内存里的通行证
    token.value = nextToken
    // 更新内存里的用户信息
    user.value = nextUser
    // 只有明确传了公司参数时才更新公司信息
    if (nextWorkspace !== undefined) {
      // 更新内存里的公司摘要
      workspace.value = nextWorkspace
    }
    // 顺手把这些信息备份到 localStorage，刷新网页也不会掉线
    try {
      // 有通行证就存起来，没有就删干净
      if (nextToken) {
        // 写入通行证缓存
        localStorage.setItem(TOKEN_KEY, nextToken)
      } else {
        // 清除旧通行证
        localStorage.removeItem(TOKEN_KEY)
      }
      // 有用户信息就转成 JSON 存起来，没有就删掉
      if (nextUser) {
        // 写入用户档案缓存
        localStorage.setItem(USER_KEY, JSON.stringify(nextUser))
      } else {
        // 清除旧用户档案
        localStorage.removeItem(USER_KEY)
      }
      // 有公司信息就存起来，没有就删掉
      if (workspace.value) {
        // 写入公司摘要缓存
        localStorage.setItem(WORKSPACE_KEY, JSON.stringify(workspace.value))
      } else {
        // 清除旧公司摘要
        localStorage.removeItem(WORKSPACE_KEY)
      }
    } catch {
      // 浏览器隐私模式禁止写入本地存储时，安静跳过不报错
    }
  }

  // 切换账号或退出登录时，把旧账号的聊天和文档缓存全倒空，防止下一个人看到
  function clearWorkspaceStores() {
    // 清空可见公司列表
    workspaces.value = []
    // 清空聊天仓库里的会话、消息和流式连接
    useChatStore().reset()
    // 清空文档仓库里的列表、切片和轮询定时器
    useDocumentsStore().reset()
  }

  // 退出登录：先倒空业务缓存，再撕掉本地和内存里的通行证
  function logout() {
    // 清理聊天和文档缓存，守住多租户隔离底线
    clearWorkspaceStores()
    // 清空通行证、用户和工作区状态
    persistSession(null, null, null)
  }

  // 网页刚启动时执行一次：把认证钩子挂好，并尝试用旧通行证自动恢复登录
  async function init() {
    // 如果已经初始化过，就不重复干活
    if (initialized.value) return
    // 告诉底层请求客户端：去哪里取通行证，以及 401 过期时自动退出登录
    configureApiAuth(
      () => token.value,
      () => {
        // 通行证过期立刻登出清理
        logout()
      }
    )

    // 尝试从浏览器抽屉里翻出上次登录留下的缓存
    try {
      // 取出上次存的 JWT 通行证
      const savedToken = localStorage.getItem(TOKEN_KEY)
      // 取出上次存的用户 JSON
      const savedUser = localStorage.getItem(USER_KEY)
      // 取出上次存的公司 JSON
      const savedWorkspace = localStorage.getItem(WORKSPACE_KEY)
      // 只要本地有旧通行证，就先临时恢复并向后端验真假
      if (savedToken) {
        // 先把通行证装回内存，等会儿发 /auth/me 要用到
        token.value = savedToken
        // 试着还原缓存的用户对象
        if (savedUser) {
          // 防止缓存里的 JSON 坏掉导致白屏
          try {
            // 解析用户档案
            user.value = JSON.parse(savedUser) as UserProfile
          } catch {
            // 解析坏了就置空
            user.value = null
          }
        }
        // 试着还原缓存的公司对象
        if (savedWorkspace) {
          // 防止公司 JSON 坏掉导致异常
          try {
            // 解析公司摘要
            workspace.value = JSON.parse(savedWorkspace) as WorkspaceSummary
          } catch {
            // 解析坏了就置空
            workspace.value = null
          }
        }
        // 发一次 /auth/me 找后端核对通行证是不是还有效、角色有没有变
        try {
          // 拿到后端最新确认的用户和公司信息
          const me = await authApi.me()
          // 用后端权威数据刷新本地缓存
          persistSession(savedToken, me.user, me.workspace)
        } catch {
          // 通行证失效或被拉黑了，直接彻底退出登录
          logout()
        }
      }
    } catch {
      // 读取本地存储异常时，安全退回未登录状态
      logout()
    } finally {
      // 不管成不成功，都标记初始化已完成，让路由门卫放行
      initialized.value = true
    }
  }

  // 用邮箱和密码登录：成功后先清旧缓存，再把新身份存起来
  async function login(payload: LoginRequest) {
    // 打开加载转圈状态
    loading.value = true
    // 尝试调用后端登录接口
    try {
      // 发送账号密码并拿到通行证与用户信息
      const res = await authApi.login(payload)
      // 先清空上一个账号可能残留的聊天和文档数据
      clearWorkspaceStores()
      // 保存新账号的通行证、档案和公司信息
      persistSession(res.accessToken, res.user, res.workspace)
      // 把完整登录响应返回给页面
      return res
    } finally {
      // 不管成功还是密码错误，最后都关掉转圈状态
      loading.value = false
    }
  }

  // 注册新公司与管理员账号：注册成功会自动拿到通行证直接登录
  async function register(payload: RegisterRequest) {
    // 打开加载转圈状态
    loading.value = true
    // 尝试调用后端注册接口
    try {
      // 提交注册信息并拿回新通行证
      const res = await authApi.register(payload)
      // 先清空旧账号残留数据
      clearWorkspaceStores()
      // 保存刚注册好的新身份
      persistSession(res.accessToken, res.user, res.workspace)
      // 把注册结果返回给页面
      return res
    } finally {
      // 结束后关掉转圈状态
      loading.value = false
    }
  }

  // 拉取当前账号有权限查看的所有公司工作区列表
  async function fetchWorkspaces() {
    // 尝试向后端拉取公司清单
    try {
      // 拿到列表并存进响应式状态
      workspaces.value = await workspaceApi.listWorkspaces()
      // 返回最新列表
      return workspaces.value
    } catch {
      // 拉取失败时先沿用已有列表，不把页面弄崩
      return workspaces.value
    }
  }

  // 查询后端有没有开启体验演示模式（登录页要展示一键演示卡片）
  async function fetchDemoStatus() {
    // 尝试向后端询问演示账号配置
    try {
      // 保存演示状态和账号列表
      demoStatus.value = await authApi.demoStatus()
      // 返回演示状态
      return demoStatus.value
    } catch {
      // 连不上后端时默认当作没开启演示模式
      demoStatus.value = { enabled: false }
      // 返回兜底状态
      return demoStatus.value
    }
  }

  // 检查后端健康状态（数据库、向量库、AI 模型名称）
  async function fetchHealth() {
    // 尝试请求健康检查接口
    try {
      // 存下最新的系统体检报告
      health.value = await healthApi.getHealth()
      // 返回体检结果
      return health.value
    } catch {
      // 查不到就清空健康信息并返回 null
      health.value = null
      // 返回 null 表示暂未连上
      return null
    }
  }

  // 把所有身份状态、权限开关和操作方法暴露给各个页面使用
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
