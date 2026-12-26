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

export const healthApi = {
  getHealth: () =>
    apiRequest<HealthResponse>('/health', {
      absoluteUrl: getHealthUrl(),
      skipAuth: true
    })
}

export const authApi = {
  demoStatus: () =>
    apiRequest<DemoStatusResponse>('/auth/demo-status', {
      skipAuth: true
    }),
  register: (body: RegisterRequest) =>
    apiRequest<AuthResponse>('/auth/register', {
      method: 'POST',
      body,
      skipAuth: true
    }),
  login: (body: LoginRequest) =>
    apiRequest<AuthResponse>('/auth/login', {
      method: 'POST',
      body,
      skipAuth: true
    }),
  me: () => apiRequest<AuthMeResponse>('/auth/me')
}

export const workspaceApi = {
  getWorkspace: () => apiRequest<WorkspaceSummary>('/workspace'),
  listWorkspaces: () => apiRequest<WorkspaceSummary[]>('/workspaces'),
  listUsers: () => apiRequest<UserProfile[]>('/workspace/users'),
  createUser: (body: CreateWorkspaceUserRequest) =>
    apiRequest<UserProfile>('/workspace/users', {
      method: 'POST',
      body
    }),
  updateUser: (userId: string, body: UpdateWorkspaceUserRequest) =>
    apiRequest<UserProfile>(`/workspace/users/${userId}`, {
      method: 'PATCH',
      body
    })
}

export const documentsApi = {
  list: (params?: {
    status?: string
    category?: string
    accessLevel?: string
    q?: string
    workspaceId?: string
  }) => {
    const query = new URLSearchParams()
    if (params?.status) query.set('status', params.status)
    if (params?.category) query.set('category', params.category)
    if (params?.accessLevel) query.set('accessLevel', params.accessLevel)
    if (params?.q) query.set('q', params.q)
    if (params?.workspaceId) query.set('workspaceId', params.workspaceId)
    const qs = query.toString()
    return apiRequest<DocumentItem[]>(qs ? `/documents?${qs}` : '/documents')
  },
  get: (id: string) => apiRequest<DocumentItem>(`/documents/${id}`),
  getChunks: (id: string) => apiRequest<DocumentChunk[]>(`/documents/${id}/chunks`),
  upload: (params: {
    file: File
    title?: string
    category?: string
    accessLevel: AccessLevel
    targetWorkspaceId?: string
    idempotencyKey?: string
  }) => {
    const formData = new FormData()
    formData.append('file', params.file)
    if (params.title?.trim()) formData.append('title', params.title.trim())
    if (params.category?.trim()) formData.append('category', params.category.trim())
    formData.append('accessLevel', params.accessLevel)
    if (params.targetWorkspaceId?.trim()) {
      formData.append('targetWorkspaceId', params.targetWorkspaceId.trim())
    }

    const headers: Record<string, string> = {}
    if (params.idempotencyKey) {
      headers['Idempotency-Key'] = params.idempotencyKey
    }

    return apiRequest<DocumentItem>('/documents/upload', {
      method: 'POST',
      body: formData,
      headers
    })
  },
  retry: (id: string) =>
    apiRequest<DocumentItem>(`/documents/${id}/retry`, {
      method: 'POST'
    }),
  remove: (id: string) =>
    apiRequest<void>(`/documents/${id}`, {
      method: 'DELETE'
    })
}

export const knowledgeApi = {
  search: (body: SearchRequest) => {
    const payload: Record<string, unknown> = {
      query: body.query,
      mode: body.mode,
      topK: body.topK,
      category: body.category?.trim() ? body.category.trim() : null,
      accessLevel: body.accessLevel || null
    }
    if (body.workspaceId?.trim()) {
      payload.workspaceId = body.workspaceId.trim()
    }
    return apiRequest<SearchResponse>('/knowledge/search', {
      method: 'POST',
      body: payload
    })
  }
}

export const conversationsApi = {
  list: () => apiRequest<Conversation[]>('/conversations'),
  create: (title?: string) =>
    apiRequest<Conversation>('/conversations', {
      method: 'POST',
      body: title ? { title } : {}
    }),
  getDetail: (conversationId: string) =>
    apiRequest<ConversationDetail>(`/conversations/${conversationId}`),
  rename: (conversationId: string, title: string) =>
    apiRequest<Conversation>(`/conversations/${conversationId}`, {
      method: 'PATCH',
      body: { title }
    }),
  remove: (conversationId: string) =>
    apiRequest<void>(`/conversations/${conversationId}`, {
      method: 'DELETE'
    })
}

function buildChatPayload(body: ChatAskRequest): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    conversationId: body.conversationId ?? null,
    message: body.message,
    retrievalMode: body.retrievalMode,
    topK: body.topK,
    idempotencyKey: body.idempotencyKey ?? null
  }
  if (body.workspaceId?.trim()) {
    payload.workspaceId = body.workspaceId.trim()
  }
  return payload
}

export const chatApi = {
  ask: (body: ChatAskRequest, idempotencyKey?: string) =>
    apiRequest<ChatAskResponse>('/chat/ask', {
      method: 'POST',
      body: buildChatPayload(body),
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined
    }),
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

export const agentApi = {
  listRuns: () => apiRequest<AgentRunSummary[]>('/agent/runs'),
  getRun: (runId: string) => apiRequest<AgentRunDetail>(`/agent/runs/${runId}`),
  interruptRun: (runId: string) =>
    apiRequest<AgentRunDetail>(`/agent/runs/${runId}/interrupt`, {
      method: 'POST'
    }),
  resumeRun: (runId: string, idempotencyKey?: string) =>
    apiRequest<ChatAskResponse>(`/agent/runs/${runId}/resume`, {
      method: 'POST',
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined
    }),
  listApprovals: (status?: string) =>
    apiRequest<ApprovalRequest[]>(
      status ? `/agent/approvals?status=${encodeURIComponent(status)}` : '/agent/approvals'
    ),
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

export const adminApi = {
  overview: () => apiRequest<AdminOverview>('/admin/overview'),
  retrievalLogs: () => apiRequest<RetrievalLogItem[]>('/admin/retrieval-logs'),
  usage: () => apiRequest<UsageSummary>('/admin/usage'),
  evaluation: () => apiRequest<EvaluationSummary>('/admin/evaluation')
}
