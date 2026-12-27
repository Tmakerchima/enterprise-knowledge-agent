// 用户角色等级：全球管理员（管所有公司）、公司管理员、普通员工
export type Role = 'GLOBAL_ADMIN' | 'ADMIN' | 'MEMBER'

// 员工所属部门清单（决定能否看到财务等特定密级资料）
export type Department =
  | 'GENERAL'
  | 'FINANCE'
  | 'HR'
  | 'LEGAL'
  | 'SUPPORT'
  | 'ENGINEERING'

// 文档访问密级：全员可见、仅财务/管理员、仅管理员
export type AccessLevel = 'ALL_EMPLOYEES' | 'FINANCE' | 'ADMIN_ONLY'

// 文档从上传到建完索引要走完的状态流水线
export type DocumentStatus =
  | 'PENDING'
  | 'PARSING'
  | 'CHUNKING'
  | 'EMBEDDING'
  | 'READY'
  | 'FAILED'

// 知识检索的三种搜法：混合双保险、纯语义向量、纯关键词匹配
export type RetrievalMode = 'HYBRID' | 'VECTOR' | 'KEYWORD'

// AI 智能体状态机的 10 个固定站点，每一步都透明可追踪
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

// 人工审批单的三种结果：待审批、已批准、已拒绝
export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

// 后端接口报错时统一返回的错误数据包结构
export interface ApiErrorPayload {
  // 出错的时间戳
  timestamp?: string
  // HTTP 状态码（如 400、401、403、500）
  status: number
  // 英文错误摘要
  error?: string
  // 自定义业务错误代号
  code?: string
  // 给人看的错误说明文字
  message: string
  // 出错的后端接口路径
  path?: string
  // 表单校验失败时，每个字段对应的具体报错原因
  validationErrors?: Record<string, string>
}

// 后端健康体检接口返回的系统状态报告
export interface HealthResponse {
  // 服务总状态（通常为 UP）
  status: string
  // 数据库连接状态
  database: string
  // 向量存储模式（比如 pgvector 或内存回退）
  vectorStoreMode: string
  // 当前启用的 AI 对话厂商名字
  aiProvider: string
  // 是否已经配置好可用的大模型密钥
  aiConfigured: boolean
  // 正在使用的对话模型名（如 deepseek-chat）
  chatModel?: string
  // 负责把文字转成向量的嵌入引擎名称
  embeddingProvider?: string
  // 体检报告生成时间
  timestamp?: string
}

// 单个员工账号的个人档案
export interface UserProfile {
  // 用户唯一编号
  id: string
  // 所属公司工作区的编号
  workspaceId: string
  // 所属公司的中文或英文名称
  workspaceName?: string
  // 登录用的企业邮箱
  email: string
  // 员工真实姓名
  fullName: string
  // 账号权限角色
  role: Role
  // 所属业务部门
  department: Department
  // 账号是否处于启用状态（false 表示被停用）
  active: boolean
  // 账号创建时间
  createdAt: string
}

// 一家公司工作区（租户）的基本概况
export interface WorkspaceSummary {
  // 公司工作区唯一编号
  id: string
  // 公司名称
  name: string
  // 网址友好短标识
  slug?: string
  // 订阅套餐类型
  plan?: string
  // 成员数量
  memberCount?: number
  // 兼容字段：用户数量
  userCount?: number
  // 该公司已上传的文档总数
  documentCount?: number
  // 该公司生成的总知识卡片（切片）数
  chunkCount?: number
  // 工作区创建时间
  createdAt?: string
}

// 登录或注册成功后后端返回的身份大礼包
export interface AuthResponse {
  // JWT 数字通行证字符串
  accessToken: string
  // 令牌类型（通常是 Bearer）
  tokenType: string
  // 通行证还有多少秒过期
  expiresIn: number
  // 当前登录人的档案信息
  user: UserProfile
  // 当前所属公司的概况
  workspace: WorkspaceSummary
}

// 调用 /auth/me 刷新当前登录身份时返回的结构
export interface AuthMeResponse {
  // 最新确认的用户档案
  user: UserProfile
  // 最新确认的公司工作区概况
  workspace: WorkspaceSummary
}

// 登录页“一键体验”演示账号卡片的展示信息
export interface DemoAccountInfo {
  // 演示账号邮箱
  email: string
  // 卡片上显示的亲切名字
  displayName?: string
  // 该演示账号的角色
  role: Role
  // 该演示账号的部门
  department: Department
  // 可选的一键自动填充演示密码
  demoPassword?: string | null
}

// 查询体验演示模式是否开启的接口响应
export interface DemoStatusResponse {
  // 是否开启了演示体验账号功能
  enabled: boolean
  // 演示环境的默认公司名
  workspaceName?: string
  // 可供一键填入的演示账号列表
  accounts?: DemoAccountInfo[]
  // 演示密码的简短提示语
  passwordHint?: string
  // 额外说明文字
  message?: string
}

// 注册新公司与管理员时提交的表单数据
export interface RegisterRequest {
  // 新公司的名称
  workspaceName: string
  // 管理员姓名
  fullName: string
  // 登录邮箱
  email: string
  // 登录密码
  password: string
}

// 登录时提交的邮箱和密码
export interface LoginRequest {
  // 账号邮箱
  email: string
  // 账号密码
  password: string
}

// 管理员在公司里新建员工账号时提交的资料
export interface CreateWorkspaceUserRequest {
  // 新员工邮箱
  email: string
  // 新员工姓名
  fullName: string
  // 初始登录密码
  password: string
  // 分配的权限角色
  role: Role
  // 分配的所属部门
  department: Department
}

// 管理员修改员工信息时的可选更新字段
export interface UpdateWorkspaceUserRequest {
  // 新的姓名
  fullName?: string
  // 新的权限角色
  role?: Role
  // 新的所属部门
  department?: Department
  // 启用或停用该账号
  active?: boolean
}

// 文档库列表里单篇企业文档的完整信息
export interface DocumentItem {
  // 文档唯一编号
  id: string
  // 文档属于哪家公司
  workspaceId?: string
  // 所属公司名称
  workspaceName?: string
  // 文档展示标题
  title: string
  // 上传时的原始文件名
  fileName: string
  // 文件格式类型（如 pdf、docx、md）
  fileType?: string
  // 文件大小（单位：字节）
  fileSizeBytes: number
  // 文件内容 SHA-256 指纹（防止重复存两份一模一样的文件）
  contentHash?: string
  // 文档所属业务分类（如 HR、FINANCE）
  category?: string
  // 文档的 RBAC 访问权限密级
  accessLevel: AccessLevel
  // 文档当前在解析流水线中的状态
  status: DocumentStatus
  // 这篇文档一共被切成了多少条知识卡片
  chunkCount: number
  // 如果解析失败，这里记录具体的出错原因
  errorMessage?: string | null
  // 上传者用户编号
  uploadedBy?: string
  // 上传者姓名
  uploadedByName?: string
  // 是否命中了文件指纹去重（直接复用旧记录）
  deduplicated?: boolean
  // 上传创建时间
  createdAt: string
  // 最近更新时间
  updatedAt?: string
}

// 一篇文档切出来的单条“知识小卡片”（切片）
export interface DocumentChunk {
  // 切片唯一编号
  id: string
  // 所属文档的编号
  documentId: string
  // 所属文档的标题
  documentTitle?: string
  // 所属文档的原始文件名
  fileName?: string
  // 这张卡片在原文档里的排列序号
  chunkIndex: number
  // 在原文档里的页码（PDF 通常有）
  pageNumber?: number | null
  // 所在的小节标题
  sectionTitle?: string | null
  // 所在的段落序号
  paragraphIndex?: number | null
  // 这张知识卡片里的完整正文内容
  content: string
  // 估算大约占多少个大模型 Token
  tokenEstimate?: number
  // 继承自原文档的访问密级
  accessLevel?: AccessLevel
  // 继承自原文档的业务分类
  category?: string
}

// 知识检索实验室发起一次搜索时的请求参数
export interface SearchRequest {
  // 要搜的问题或关键词
  query: string
  // 检索模式（混合 / 向量 / 关键词）
  mode: RetrievalMode
  // 最多返回排名前几条结果
  topK: number
  // 可选：只搜某个业务分类
  category?: string | null
  // 可选：只搜某个访问密级
  accessLevel?: AccessLevel | null
  // 可选：全球管理员限定只搜某家公司
  workspaceId?: string | null
}

// 知识检索命中的单条切片及其详细打分
export interface SearchResultItem {
  // 命中的切片编号
  chunkId: string
  // 所属文档编号
  documentId: string
  // 所属公司工作区编号
  workspaceId?: string
  // 所属公司名称
  workspaceName?: string
  // 所属文档标题
  documentTitle: string
  // 所属文档文件名
  fileName: string
  // 这条资料的访问权限密级
  accessLevel: AccessLevel
  // 业务分类
  category?: string
  // 原文页码
  pageNumber?: number | null
  // 原文小节标题
  sectionTitle?: string | null
  // 原文段落号
  paragraphIndex?: number | null
  // 切片序号
  chunkIndex?: number
  // 切片完整内容
  content: string
  // 截取出来的精华摘要片段
  snippet: string
  // 向量语义相似度得分
  vectorScore?: number | null
  // 关键词 BM25 匹配得分
  keywordScore?: number | null
  // 倒数排名融合（RRF）综合得分
  rrfScore?: number | null
  // 经过重排后的最终排序总分
  finalScore: number
}

// 一次知识检索请求返回的完整榜单和耗时
export interface SearchResponse {
  // 刚才搜的关键词
  query: string
  // 本次使用的检索模式
  mode: RetrievalMode
  // 检索花费了多少毫秒
  latencyMs: number
  // 一共命中了多少条资料
  totalHits: number
  // 按相关度从高到低排好序的结果列表
  results: SearchResultItem[]
}

// AI 回答中 [1]、[2] 背后对应的单条原文引用证据
export interface Citation {
  // 从 1 开始的引用角标编号
  index: number
  // 对应的知识切片编号
  chunkId?: string
  // 对应的文档编号
  documentId?: string
  // 所属公司编号
  workspaceId?: string
  // 所属公司名称
  workspaceName?: string
  // 引用的文档标题
  documentTitle: string
  // 引用的原始文件名
  fileName: string
  // 原文页码
  pageNumber?: number | null
  // 原文小节标题
  sectionTitle?: string | null
  // 引用的原文摘录片段
  snippet: string
  // 这条证据的相关度得分
  score?: number | null
  // 这条证据的访问密级
  accessLevel?: AccessLevel
}

// 单次 AI 问答消耗的字数（Token）与折算美元费用
export interface TokenUsage {
  // 发给大模型的提示词和资料占了多少 Token
  promptTokens: number
  // 大模型生成的回答占了多少 Token
  completionTokens: number
  // 输入加输出一共用了多少 Token
  totalTokens: number
  // 估算花掉了多少美元
  estimatedCostUsd: number
}

// 智能体状态机走过的其中一小步的轨迹记录
export interface AgentStepTrace {
  // 步骤记录编号
  id?: string
  // 第几步执行
  stepOrder?: number
  // 从哪个状态站出发
  fromState?: string
  // 走到哪个状态站
  toState?: string
  // 这一步的易懂名称
  stepName?: string
  // 如果这一步调用了工具，记下工具名字
  toolName?: string | null
  // 这一步收到的输入参数 JSON
  inputJson?: string | null
  // 这一步跑出来的输出结果 JSON
  outputJson?: string | null
  // 这一步的执行状态（成功/失败等）
  status?: string
  // 这一步花了多少毫秒
  latencyMs?: number | null
  // 如果这一步出错，记录报错信息
  errorMessage?: string | null
  // 这一步发生的时间
  createdAt?: string
}

// 一张需要管理员点头的敏感操作人工审批单
export interface ApprovalRequest {
  // 审批单唯一编号
  id: string
  // 关联的智能体运行任务编号
  runId: string
  // 所属公司工作区编号
  workspaceId?: string
  // 发起这个操作的员工编号
  requestedBy?: string
  // 发起这个操作的员工姓名
  requestedByName?: string
  // AI 准备调用的敏感工具名称
  toolName: string
  // 用一句话概括 AI 想干什么大事
  actionSummary?: string
  // 准备传给工具的具体参数 JSON
  argumentsJson?: string
  // 当前审批状态（待批 / 已批 / 已拒）
  status: ApprovalStatus
  // 审批管理员的编号
  reviewedBy?: string | null
  // 审批管理员的姓名
  reviewedByName?: string | null
  // 管理员写下的审批意见
  reviewComment?: string | null
  // 批准后工具真正跑出来的执行结果 JSON
  resultJson?: string | null
  // 审批单创建时间
  createdAt: string
  // 管理员作出决定的时间
  reviewedAt?: string | null
}

// 历史记录列表里单次智能体运行的简要概览
export interface AgentRunSummary {
  // 运行任务唯一编号
  id: string
  // 所属聊天会话编号
  conversationId?: string | null
  // 提问用户编号
  userId?: string
  // 提问用户邮箱
  userEmail?: string
  // 用户当时问的问题原文
  userMessage: string
  // 任务最终或当前停靠的状态机站点
  state: AgentRunState
  // 当前所在步骤说明
  currentStep?: string | null
  // 回答是否有真实知识库证据撑腰（防幻觉标记）
  grounded?: boolean | null
  // 整次运行总共花了多少毫秒
  latencyMs?: number | null
  // 任务开始时间
  createdAt: string
  // 最近更新时间
  updatedAt?: string
}

// 展开查看某次智能体运行时的完整详细档案（继承简要概览）
export interface AgentRunDetail extends AgentRunSummary {
  // 用户是不是按下过中断停止按钮
  interruptRequested?: boolean
  // 用于断点恢复的存档快照 JSON
  checkpointJson?: string | null
  // AI 最终给出的完整答案
  finalAnswer?: string | null
  // 如果运行失败，记录具体错误原因
  errorMessage?: string | null
  // 完整的状态机每一步轨迹清单
  stepTraces?: AgentStepTrace[]
  // 如果正在等人工审批，附上对应的审批单
  pendingApproval?: ApprovalRequest | null
  // 本次运行的 Token 消耗和费用
  usage?: TokenUsage | null
}

// 管理员批准或拒绝审批单后后端返回的联动结果
export interface ApprovalDecisionResponse {
  // 更新后的审批单状态
  approval: ApprovalRequest
  // 继续跑完或终止后的智能体运行详情
  run: AgentRunDetail
  // 批准执行后生成的新回答（如果有）
  answer?: string | null
}

// 侧边栏会话列表里的单条聊天主题摘要
export interface Conversation {
  // 会话唯一编号
  id: string
  // 会话标题（可重命名）
  title: string
  // 这段聊天里一共有多少条消息
  messageCount?: number
  // 会话创建时间
  createdAt: string
  // 最近一次聊天的更新时间
  updatedAt: string
}

// 聊天气泡上方实时展示的“思考与执行步骤”单条进度项（类似 Codex / Antigravity）
export interface ThinkingStep {
  // 步骤唯一标识（收到同一 id 会原地更新为完成或失败）
  id: string
  // 对应的智能体状态机站点名
  state?: AgentRunState
  // 给用户看的简洁中文步骤标题
  title: string
  // 补充细节说明（如命中的文档数量、工具参数安检结论）
  detail?: string
  // 当前执行状态：进行中、已完成、执行失败
  status: 'running' | 'done' | 'failed'
  // 如果这一步调用了工具，记录工具名称
  toolName?: string | null
  // 这一步花费的毫秒耗时
  durationMs?: number | null
}

// 聊天画布上的单条气泡消息（用户问的或 AI 答的）
export interface ChatMessage {
  // 消息唯一编号
  id: string
  // 所属会话编号
  conversationId?: string
  // 说话人身份：用户、AI 助手或系统提示
  role: 'USER' | 'ASSISTANT' | 'SYSTEM'
  // 消息正文（支持 Markdown）
  content: string
  // 这条 AI 回答是否基于真实文档证据（false 代表证据不足拒答）
  grounded?: boolean | null
  // 这条回答用到的原文引用列表
  citations?: Citation[]
  // 背后的智能体运行任务编号
  agentRunId?: string | null
  // 这条回答对应的智能体最终或实时状态
  agentState?: AgentRunState | null
  // 智能体思考和检索的每一步轨迹
  stepTraces?: AgentStepTrace[]
  // 展示在气泡上方的实时思考与执行步骤清单
  thinkingSteps?: ThinkingStep[]
  // 大模型实时流式吐出的深度思考草稿文本（例如 DeepSeek reasoning_content）
  reasoningText?: string
  // 挂在这条消息下的人工审批卡片（如果有）
  pendingApproval?: ApprovalRequest | null
  // 生成这条回答消耗的 Token 和费用
  usage?: TokenUsage | null
  // 本条回答总耗时（毫秒）
  latencyMs?: number | null
  // 消息发送时间
  createdAt: string
  // 是否还在像打字机一样实时吐字中
  streaming?: boolean
  // 如果生成失败，展示在气泡里的报错文字
  error?: string | null
}

// 打开某段历史聊天时拿回来的完整详情（标题 + 所有消息）
export interface ConversationDetail {
  // 会话编号
  id: string
  // 会话标题
  title: string
  // 会话创建时间
  createdAt: string
  // 最近更新时间
  updatedAt: string
  // 按时间排好序的历史消息数组
  messages: ChatMessage[]
}

// 前端向 AI 提问时打包发送的请求参数
export interface ChatAskRequest {
  // 所属会话编号（新对话时传 null）
  conversationId?: string | null
  // 用户刚输入的问题文字
  message: string
  // 希望使用的知识库检索模式
  retrievalMode?: RetrievalMode
  // 最多参考排名前几条知识切片
  topK?: number
  // 防重复提交的幂等键
  idempotencyKey?: string | null
  // 全球管理员可选：限定只查某家公司的知识库
  workspaceId?: string | null
}

// AI 回答完毕后返回的完整结果包（非流式和流式 done 事件共用）
export interface ChatAskResponse {
  // 所属会话编号（新建会话时会返回正式编号）
  conversationId: string
  // 存进数据库后的消息编号
  messageId?: string
  // 这次智能体运行的编号
  runId: string
  // 智能体结束时的状态
  state: AgentRunState
  // AI 给出的完整文字回答
  answer: string
  // 回答是否有充分文档证据支撑
  grounded: boolean
  // 附带的原文引用证据清单
  citations: Citation[]
  // 若暂停等待审批，附带审批单
  pendingApproval?: ApprovalRequest | null
  // 完整的状态机执行轨迹
  stepTraces?: AgentStepTrace[]
  // Token 用量与费用明细
  usage?: TokenUsage | null
  // 总耗时（毫秒）
  latencyMs?: number
}

// 仪表盘总览页展示的全盘核心统计数字
export interface AdminOverview {
  // 文档总数
  totalDocuments: number
  // 已就绪可搜的文档数
  readyDocuments: number
  // 正在解析处理中的文档数
  processingDocuments: number
  // 处理失败的文档数
  failedDocuments: number
  // 总知识卡片（切片）数
  totalChunks: number
  // 成员账号总数
  totalUsers: number
  // 历史对话总数
  totalConversations: number
  // 累计问答与检索次数
  totalQueries: number
  // 当前等待管理员处理的审批单数量
  pendingApprovals: number
  // 平均知识检索耗时（毫秒）
  avgRetrievalLatencyMs: number
  // 累计消耗的大模型总 Token 数
  totalTokens: number
  // 累计估算总费用（美元）
  estimatedCostUsd: number
  // 统计覆盖的公司数量（全球管理员可见）
  workspaceCount?: number
  // 是否处于跨公司全球统计视角
  globalScope?: boolean
}

// 单条历史 RAG 检索审计日志记录
export interface RetrievalLogItem {
  // 日志唯一编号
  id: string
  // 发起检索的用户编号
  userId?: string
  // 发起检索的用户邮箱
  userEmail?: string
  // 当时搜索的问题文本
  query: string
  // 当时用的检索模式
  mode: RetrievalMode
  // 请求返回的最大条数
  topK?: number
  // 实际搜到了几条切片
  resultCount: number
  // 第一名结果的最高分
  topScore?: number | null
  // 是否通过了证据充足判定
  grounded?: boolean | null
  // 这次检索花了多少毫秒
  latencyMs: number
  // 检索发生的时间
  createdAt: string
}

// 按操作类型（聊天、嵌入等）分类统计的 Token 花销
export interface UsageByOperation {
  // 操作类型名字
  operation: string
  // 调用次数
  count: number
  // 消耗的总 Token 数
  totalTokens: number
  // 估算花费（美元）
  estimatedCostUsd: number
}

// 系统大模型 Token 消耗与费用的总账单
export interface UsageSummary {
  // 累计输入 Prompt Token 数
  totalPromptTokens: number
  // 累计输出 Completion Token 数
  totalCompletionTokens: number
  // 累计总 Token 数
  totalTokens: number
  // 累计总估算费用（美元）
  estimatedCostUsd: number
  // 累计调用大模型次数
  requestCount: number
  // 按操作类别拆分的明细账单
  byOperation?: UsageByOperation[]
  // 最近几条详细调用日志
  recentLogs?: Array<Record<string, unknown>>
}

// 自动化 RAG 质量评测与安全防泄密体检报告
export interface EvaluationSummary {
  // 总共跑了多少道评测考题
  totalCases: number
  // 答对通过了多少道题
  passedCases: number
  // 有据回答准确率（0~1）
  groundedAccuracy: number
  // 原文引用溯源准确率（0~1）
  citationAccuracy: number
  // 遇到没答案问题时老实拒答的比例（0~1）
  unanswerableRefusalRate: number
  // RBAC 越权泄密次数（理想必须为 0）
  rbacLeakCount: number
  // 跨公司串门泄密次数（理想必须为 0）
  crossTenantLeakCount: number
  // 跑评测时用的 AI 提供商名称
  aiProvider?: string
  // 评测执行时间
  executedAt?: string
  // 每道考题的逐条打分详情
  results?: Array<Record<string, unknown>>
}
