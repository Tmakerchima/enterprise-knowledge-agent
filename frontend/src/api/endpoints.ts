// 引入底层网络快递员、流式水管工具，以及所有后端接口的请求/响应类型说明书
import { apiRequest, getHealthUrl, streamSsePost, type StreamHandlers } from './client'
import type {
  AccessLevel,
  AdminOverview,
  AgentRunDetail,
  AgentRunSummary,
  ApprovalDecisionResponse,
  ApprovalRequest,
  AuthMeResponse,
  AuthResponse,
  ChatAskRequest,
  ChatAskResponse,
  Conversation,
  ConversationDetail,
  CreateWorkspaceUserRequest,
  DemoStatusResponse,
  DocumentChunk,
  DocumentItem,
  EvaluationSummary,
  HealthResponse,
  LoginRequest,
  RegisterRequest,
  RetrievalLogItem,
  SearchRequest,
  SearchResponse,
  UpdateWorkspaceUserRequest,
  UsageSummary,
  UserProfile,
  WorkspaceSummary
} from '@/types/api'

// 系统健康检查接口组：用来看后端、数据库、向量库和 AI 引擎健不健康
export const healthApi = {
  // 敲门问后端状态（公开接口，不用带登录通行证）
  getHealth: () =>
    apiRequest<HealthResponse>('/health', {
      absoluteUrl: getHealthUrl(),
      skipAuth: true
    })
}

// 账号登录与注册接口组
export const authApi = {
  // 查询体验演示账号有没有开启，以及有哪些一键登录角色
  demoStatus: () =>
    apiRequest<DemoStatusResponse>('/auth/demo-status', {
      skipAuth: true
    }),
  // 提交新公司和新管理员信息完成注册
  register: (body: RegisterRequest) =>
    apiRequest<AuthResponse>('/auth/register', {
      method: 'POST',
      body,
      skipAuth: true
    }),
  // 用邮箱和密码换取 JWT 数字通行证
  login: (body: LoginRequest) =>
    apiRequest<AuthResponse>('/auth/login', {
      method: 'POST',
      body,
      skipAuth: true
    }),
  // 拿着现有通行证问后端“我是谁、属于哪家公司”
  me: () => apiRequest<AuthMeResponse>('/auth/me')
}

// 公司工作区与成员管理接口组
export const workspaceApi = {
  // 获取当前所在公司工作区的基本信息
  getWorkspace: () => apiRequest<WorkspaceSummary>('/workspace'),
  // 列出当前账号有权限看到的所有公司工作区（全球管理员能看全园区）
  listWorkspaces: () => apiRequest<WorkspaceSummary[]>('/workspaces'),
  // 列出当前工作区里的所有员工账号
  listUsers: () => apiRequest<UserProfile[]>('/workspace/users'),
  // 管理员在公司里新建一名员工账号
  createUser: (body: CreateWorkspaceUserRequest) =>
    apiRequest<UserProfile>('/workspace/users', {
      method: 'POST',
      body
    }),
  // 管理员修改某位员工的姓名、角色、部门或启停状态
  updateUser: (userId: string, body: UpdateWorkspaceUserRequest) =>
    apiRequest<UserProfile>(`/workspace/users/${userId}`, {
      method: 'PATCH',
      body
    })
}

// 企业文档上传、查询、重试和删除接口组
export const documentsApi = {
  // 按状态、分类、密级、关键词或公司筛选并拉取文档列表
  list: (params?: {
    status?: string
    category?: string
    accessLevel?: string
    q?: string
    workspaceId?: string
  }) => {
    // 创建网址查询参数拼接器
    const query = new URLSearchParams()
    // 如果传了状态筛选条件就拼进去
    if (params?.status) query.set('status', params.status)
    // 如果传了分类筛选条件就拼进去
    if (params?.category) query.set('category', params.category)
    // 如果传了密级筛选条件就拼进去
    if (params?.accessLevel) query.set('accessLevel', params.accessLevel)
    // 如果传了搜索关键词就拼进去
    if (params?.q) query.set('q', params.q)
    // 如果全球管理员指定了公司就拼进去
    if (params?.workspaceId) query.set('workspaceId', params.workspaceId)
    // 转成网址问号后面的查询字符串
    const qs = query.toString()
    // 发出 GET 请求拿回符合条件的文档清单
    return apiRequest<DocumentItem[]>(qs ? `/documents?${qs}` : '/documents')
  },
  // 按文档编号查单篇文档的详细信息
  get: (id: string) => apiRequest<DocumentItem>(`/documents/${id}`),
  // 查某篇文档被切出来的所有知识小卡片（切片）
  getChunks: (id: string) => apiRequest<DocumentChunk[]>(`/documents/${id}/chunks`),
  // 用表单包裹把本地文件连同标题、分类、密级一起上传给后端
  upload: (params: {
    file: File
    title?: string
    category?: string
    accessLevel: AccessLevel
    targetWorkspaceId?: string
    idempotencyKey?: string
  }) => {
    // 创建专门用来传文件的 FormData 大包裹
    const formData = new FormData()
    // 把真正的文件放进包裹
    formData.append('file', params.file)
    // 如果填了自定义标题就一起放进去
    if (params.title?.trim()) formData.append('title', params.title.trim())
    // 如果填了文档分类就一起放进去
    if (params.category?.trim()) formData.append('category', params.category.trim())
    // 放进访问权限密级（全员 / 财务 / 管理员）
    formData.append('accessLevel', params.accessLevel)
    // 全球管理员指定上传到哪家公司时，把目标公司编号塞进去
    if (params.targetWorkspaceId?.trim()) {
      // 填入目标工作区编号
      formData.append('targetWorkspaceId', params.targetWorkspaceId.trim())
    }

    // 准备额外请求头，放防重复提交的幂等键
    const headers: Record<string, string> = {}
    // 有幂等键就贴在请求头上，防止连点两次传两份
    if (params.idempotencyKey) {
      // 设置 Idempotency-Key 头
      headers['Idempotency-Key'] = params.idempotencyKey
    }

    // 发起 POST 上传请求并返回新建好的文档记录
    return apiRequest<DocumentItem>('/documents/upload', {
      method: 'POST',
      body: formData,
      headers
    })
  },
  // 文档解析或向量化失败时，让后端重新处理一遍
  retry: (id: string) =>
    apiRequest<DocumentItem>(`/documents/${id}/retry`, {
      method: 'POST'
    }),
  // 永久删除指定编号的文档和它的所有切片
  remove: (id: string) =>
    apiRequest<void>(`/documents/${id}`, {
      method: 'DELETE'
    })
}

// 知识库混合检索接口组
export const knowledgeApi = {
  // 把搜索词和模式（混合/向量/关键词）发给后端，拿回带得分的切片榜单
  search: (body: SearchRequest) => {
    // 整理搜索参数，空白字符统一清理成 null
    const payload: Record<string, unknown> = {
      query: body.query,
      mode: body.mode,
      topK: body.topK,
      category: body.category?.trim() ? body.category.trim() : null,
      accessLevel: body.accessLevel || null
    }
    // 只有指定了特定公司范围时才带上 workspaceId
    if (body.workspaceId?.trim()) {
      // 附上要限定的公司编号
      payload.workspaceId = body.workspaceId.trim()
    }
    // 调用后端混合检索接口
    return apiRequest<SearchResponse>('/knowledge/search', {
      method: 'POST',
      body: payload
    })
  }
}

// 多轮会话历史管理接口组
export const conversationsApi = {
  // 获取当前用户的全部聊天会话列表
  list: () => apiRequest<Conversation[]>('/conversations'),
  // 新建一个空白会话（可附带初始标题）
  create: (title?: string) =>
    apiRequest<Conversation>('/conversations', {
      method: 'POST',
      body: title ? { title } : {}
    }),
  // 拉取某段会话里的所有历史聊天消息
  getDetail: (conversationId: string) =>
    apiRequest<ConversationDetail>(`/conversations/${conversationId}`),
  // 给某段会话换一个更好记的标题
  rename: (conversationId: string, title: string) =>
    apiRequest<Conversation>(`/conversations/${conversationId}`, {
      method: 'PATCH',
      body: { title }
    }),
  // 删除某段历史会话和里面的聊天记录
  remove: (conversationId: string) =>
    apiRequest<void>(`/conversations/${conversationId}`, {
      method: 'DELETE'
    })
}

// 整理发给 AI 对话接口的请求体，把可选字段清洗干净
function buildChatPayload(body: ChatAskRequest): Record<string, unknown> {
  // 装好会话编号、提问内容、检索模式、条数和防重键
  const payload: Record<string, unknown> = {
    conversationId: body.conversationId ?? null,
    message: body.message,
    retrievalMode: body.retrievalMode,
    topK: body.topK,
    idempotencyKey: body.idempotencyKey ?? null
  }
  // 只有全球管理员切换了指定公司范围时才传 workspaceId
  if (body.workspaceId?.trim()) {
    // 写入限定检索的公司编号
    payload.workspaceId = body.workspaceId.trim()
  }
  // 返回整理好的请求对象
  return payload
}

// AI 智能体问答接口组（支持一次性问答和打字机流式问答）
export const chatApi = {
  // 一次性等 AI 整篇答完再拿回结果（非流式）
  ask: (body: ChatAskRequest, idempotencyKey?: string) =>
    apiRequest<ChatAskResponse>('/chat/ask', {
      method: 'POST',
      body: buildChatPayload(body),
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined
    }),
  // 打开 SSE 流式管道，像微信打字一样边想边把答案吐到屏幕上
  stream: (
    body: ChatAskRequest,
    handlers: StreamHandlers,
    options?: { signal?: AbortSignal; idempotencyKey?: string }
  ) =>
    streamSsePost('/chat/stream', buildChatPayload(body), handlers, {
      signal: options?.signal,
      headers: options?.idempotencyKey
        ? { 'Idempotency-Key': options.idempotencyKey }
        : undefined
    })
}

// AI 智能体运行轨迹与人工审批门控接口组
export const agentApi = {
  // 列出最近的智能体执行任务记录
  listRuns: () => apiRequest<AgentRunSummary[]>('/agent/runs'),
  // 查看某一次智能体运行的完整状态机步骤轨迹
  getRun: (runId: string) => apiRequest<AgentRunDetail>(`/agent/runs/${runId}`),
  // 中途按下“紧急停止”键，请求中断正在跑的智能体任务
  interruptRun: (runId: string) =>
    apiRequest<AgentRunDetail>(`/agent/runs/${runId}/interrupt`, {
      method: 'POST'
    }),
  // 从断点继续恢复被暂停或中断的智能体任务
  resumeRun: (runId: string, idempotencyKey?: string) =>
    apiRequest<ChatAskResponse>(`/agent/runs/${runId}/resume`, {
      method: 'POST',
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined
    }),
  // 拉取人工审批单列表（可按 PENDING/APPROVED/REJECTED 筛选）
  listApprovals: (status?: string) =>
    apiRequest<ApprovalRequest[]>(
      status ? `/agent/approvals?status=${encodeURIComponent(status)}` : '/agent/approvals'
    ),
  // 管理员拍板：批准或拒绝某条敏感操作审批单
  decideApproval: (
    approvalId: string,
    body: { approved: boolean; comment?: string },
    idempotencyKey?: string
  ) =>
    apiRequest<ApprovalDecisionResponse>(`/agent/approvals/${approvalId}/decision`, {
      method: 'POST',
      body,
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined
    })
}

// 管理后台统计、审计日志与评测报告接口组
export const adminApi = {
  // 拉取总览仪表盘核心指标（文档数、切片数、问答耗时、花费等）
  overview: () => apiRequest<AdminOverview>('/admin/overview'),
  // 拉取历史 RAG 检索审计日志
  retrievalLogs: () => apiRequest<RetrievalLogItem[]>('/admin/retrieval-logs'),
  // 拉取大模型 Token 用量与费用汇总
  usage: () => apiRequest<UsageSummary>('/admin/usage'),
  // 拉取系统自动化 RAG 评测通过率与防泄密检查报告
  evaluation: () => apiRequest<EvaluationSummary>('/admin/evaluation')
}
