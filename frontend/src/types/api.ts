export type Role = 'GLOBAL_ADMIN' | 'ADMIN' | 'MEMBER'

export type Department =
  | 'GENERAL'
  | 'FINANCE'
  | 'HR'
  | 'LEGAL'
  | 'SUPPORT'
  | 'ENGINEERING'

export type AccessLevel = 'ALL_EMPLOYEES' | 'FINANCE' | 'ADMIN_ONLY'

export type DocumentStatus =
  | 'PENDING'
  | 'PARSING'
  | 'CHUNKING'
  | 'EMBEDDING'
  | 'READY'
  | 'FAILED'

export type RetrievalMode = 'HYBRID' | 'VECTOR' | 'KEYWORD'

export type AgentRunState =
  | 'CREATED'
  | 'PLANNING'
  | 'TOOL_VALIDATION'
  | 'RETRIEVING'
  | 'TOOL_EXECUTING'
  | 'AWAITING_APPROVAL'
  | 'SYNTHESIZING'
  | 'COMPLETED'
  | 'INTERRUPTED'
  | 'FAILED'

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface ApiErrorPayload {
  timestamp?: string
  status: number
  error?: string
  code?: string
  message: string
  path?: string
  validationErrors?: Record<string, string>
}

export interface HealthResponse {
  status: string
  database: string
  vectorStoreMode: string
  aiProvider: string
  aiConfigured: boolean
  chatModel?: string
  embeddingProvider?: string
  timestamp?: string
}

export interface UserProfile {
  id: string
  workspaceId: string
  workspaceName?: string
  email: string
  fullName: string
  role: Role
  department: Department
  active: boolean
  createdAt: string
}

export interface WorkspaceSummary {
  id: string
  name: string
  slug?: string
  plan?: string
  memberCount?: number
  userCount?: number
  documentCount?: number
  chunkCount?: number
  createdAt?: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: UserProfile
  workspace: WorkspaceSummary
}

export interface AuthMeResponse {
  user: UserProfile
  workspace: WorkspaceSummary
}

export interface DemoAccountInfo {
  email: string
  displayName?: string
  role: Role
  department: Department
  demoPassword?: string | null
}

export interface DemoStatusResponse {
  enabled: boolean
  workspaceName?: string
  accounts?: DemoAccountInfo[]
  passwordHint?: string
  message?: string
}

export interface RegisterRequest {
  workspaceName: string
  fullName: string
  email: string
  password: string
}

export interface LoginRequest {
  email: string
  password: string
}

export interface CreateWorkspaceUserRequest {
  email: string
  fullName: string
  password: string
  role: Role
  department: Department
}

export interface UpdateWorkspaceUserRequest {
  fullName?: string
  role?: Role
  department?: Department
  active?: boolean
}

export interface DocumentItem {
  id: string
  workspaceId?: string
  workspaceName?: string
  title: string
  fileName: string
  fileType?: string
  fileSizeBytes: number
  contentHash?: string
  category?: string
  accessLevel: AccessLevel
  status: DocumentStatus
  chunkCount: number
  errorMessage?: string | null
  uploadedBy?: string
  uploadedByName?: string
  deduplicated?: boolean
  createdAt: string
  updatedAt?: string
}

export interface DocumentChunk {
  id: string
  documentId: string
  documentTitle?: string
  fileName?: string
  chunkIndex: number
  pageNumber?: number | null
  sectionTitle?: string | null
  paragraphIndex?: number | null
  content: string
  tokenEstimate?: number
  accessLevel?: AccessLevel
  category?: string
}

export interface SearchRequest {
  query: string
  mode: RetrievalMode
  topK: number
  category?: string | null
  accessLevel?: AccessLevel | null
  workspaceId?: string | null
}

export interface SearchResultItem {
  chunkId: string
  documentId: string
  workspaceId?: string
  workspaceName?: string
  documentTitle: string
  fileName: string
  accessLevel: AccessLevel
  category?: string
  pageNumber?: number | null
  sectionTitle?: string | null
  paragraphIndex?: number | null
  chunkIndex?: number
  content: string
  snippet: string
  vectorScore?: number | null
  keywordScore?: number | null
  rrfScore?: number | null
  finalScore: number
}

export interface SearchResponse {
  query: string
  mode: RetrievalMode
  latencyMs: number
  totalHits: number
  results: SearchResultItem[]
}

export interface Citation {
  index: number
  chunkId?: string
  documentId?: string
  workspaceId?: string
  workspaceName?: string
  documentTitle: string
  fileName: string
  pageNumber?: number | null
  sectionTitle?: string | null
  snippet: string
  score?: number | null
  accessLevel?: AccessLevel
}

export interface TokenUsage {
  promptTokens: number
  completionTokens: number
  totalTokens: number
  estimatedCostUsd: number
}

export interface AgentStepTrace {
  id?: string
  stepOrder?: number
  fromState?: string
  toState?: string
  stepName?: string
  toolName?: string | null
  inputJson?: string | null
  outputJson?: string | null
  status?: string
  latencyMs?: number | null
  errorMessage?: string | null
  createdAt?: string
}

export interface ApprovalRequest {
  id: string
  runId: string
  workspaceId?: string
  requestedBy?: string
  requestedByName?: string
  toolName: string
  actionSummary?: string
  argumentsJson?: string
  status: ApprovalStatus
  reviewedBy?: string | null
  reviewedByName?: string | null
  reviewComment?: string | null
  resultJson?: string | null
  createdAt: string
  reviewedAt?: string | null
}

export interface AgentRunSummary {
  id: string
  conversationId?: string | null
  userId?: string
  userEmail?: string
  userMessage: string
  state: AgentRunState
  currentStep?: string | null
  grounded?: boolean | null
  latencyMs?: number | null
  createdAt: string
  updatedAt?: string
}

export interface AgentRunDetail extends AgentRunSummary {
  interruptRequested?: boolean
  checkpointJson?: string | null
  finalAnswer?: string | null
  errorMessage?: string | null
  stepTraces?: AgentStepTrace[]
  pendingApproval?: ApprovalRequest | null
  usage?: TokenUsage | null
}

export interface ApprovalDecisionResponse {
  approval: ApprovalRequest
  run: AgentRunDetail
  answer?: string | null
}

export interface Conversation {
  id: string
  title: string
  messageCount?: number
  createdAt: string
  updatedAt: string
}

export interface ChatMessage {
  id: string
  conversationId?: string
  role: 'USER' | 'ASSISTANT' | 'SYSTEM'
  content: string
  grounded?: boolean | null
  citations?: Citation[]
  agentRunId?: string | null
  agentState?: AgentRunState | null
  stepTraces?: AgentStepTrace[]
  pendingApproval?: ApprovalRequest | null
  usage?: TokenUsage | null
  latencyMs?: number | null
  createdAt: string
  streaming?: boolean
  error?: string | null
}

export interface ConversationDetail {
  id: string
  title: string
  createdAt: string
  updatedAt: string
  messages: ChatMessage[]
}

export interface ChatAskRequest {
  conversationId?: string | null
  message: string
  retrievalMode?: RetrievalMode
  topK?: number
  idempotencyKey?: string | null
  workspaceId?: string | null
}

export interface ChatAskResponse {
  conversationId: string
  messageId?: string
  runId: string
  state: AgentRunState
  answer: string
  grounded: boolean
  citations: Citation[]
  pendingApproval?: ApprovalRequest | null
  stepTraces?: AgentStepTrace[]
  usage?: TokenUsage | null
  latencyMs?: number
}

export interface AdminOverview {
  totalDocuments: number
  readyDocuments: number
  processingDocuments: number
  failedDocuments: number
  totalChunks: number
  totalUsers: number
  totalConversations: number
  totalQueries: number
  pendingApprovals: number
  avgRetrievalLatencyMs: number
  totalTokens: number
  estimatedCostUsd: number
  workspaceCount?: number
  globalScope?: boolean
}

export interface RetrievalLogItem {
  id: string
  userId?: string
  userEmail?: string
  query: string
  mode: RetrievalMode
  topK?: number
  resultCount: number
  topScore?: number | null
  grounded?: boolean | null
  latencyMs: number
  createdAt: string
}

export interface UsageByOperation {
  operation: string
  count: number
  totalTokens: number
  estimatedCostUsd: number
}

export interface UsageSummary {
  totalPromptTokens: number
  totalCompletionTokens: number
  totalTokens: number
  estimatedCostUsd: number
  requestCount: number
  byOperation?: UsageByOperation[]
  recentLogs?: Array<Record<string, unknown>>
}

export interface EvaluationSummary {
  totalCases: number
  passedCases: number
  groundedAccuracy: number
  citationAccuracy: number
  unanswerableRefusalRate: number
  rbacLeakCount: number
  crossTenantLeakCount: number
  aiProvider?: string
  executedAt?: string
  results?: Array<Record<string, unknown>>
}
