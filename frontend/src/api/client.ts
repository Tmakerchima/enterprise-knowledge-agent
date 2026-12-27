// 引入后端统一错误返回的数据格式说明书
import type { ApiErrorPayload } from '@/types/api'

// 本地开发时默认连接的后端接口根地址
const DEFAULT_API_BASE = 'http://localhost:8080/api/v1'

// 读取当前生效的后端接口根地址，并把末尾多余的斜杠剪干净
export function getApiBaseUrl(): string {
  // 优先用环境变量里的线上地址，没配就用本地默认地址
  const configured = import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE
  // 去掉网址最后多余的斜杠，防止拼路径时出现双斜杠
  return configured.replace(/\/+$/, '')
}

// 算出后端“心跳体检”接口的完整网址（用来检测服务器醒了没有）
export function getHealthUrl(): string {
  // 先拿到清理好的后端基础地址
  const base = getApiBaseUrl()
  // 如果地址以 /api/v1 结尾，去掉 /v1 再拼上 /health
  if (base.endsWith('/api/v1')) {
    // 拼出 /api/health 地址
    return `${base.slice(0, -3)}/health`
  }
  // 如果地址以 /v1 结尾，同样去掉 /v1 再拼上 /health
  if (base.endsWith('/v1')) {
    // 拼出根级 /health 地址
    return `${base.slice(0, -3)}/health`
  }
  // 其他情况直接把 /health 接在后面
  return `${base}/health`
}

// 自定义的接口报错类：把后端返回的 HTTP 状态码、错误码和提示语整整齐齐装起来
export class ApiError extends Error {
  // HTTP 状态码（如 401 未登录、403 没权限、500 服务器出错）
  status: number
  // 后端自定义的业务错误代号（比如 AI_NOT_CONFIGURED）
  code?: string
  // 表单校验没通过时，具体哪个字段错在哪里
  validationErrors?: Record<string, string>
  // 出错的接口路径
  path?: string

  // 把后端传回来的错误包组装成一个标准的 Error 对象
  constructor(payload: ApiErrorPayload) {
    // 把最易懂的报错文字交给父类 Error 当主消息
    super(payload.message || payload.error || `HTTP ${payload.status}`)
    // 给这个错误对象起名叫 ApiError，方便外面认出它
    this.name = 'ApiError'
    // 存下 HTTP 状态码
    this.status = payload.status
    // 存下可选的业务错误码
    this.code = payload.code
    // 存下可选的表单字段错误明细
    this.validationErrors = payload.validationErrors
    // 存下出错接口路径
    this.path = payload.path
  }
}

// 用来“要通行证（JWT）”的小回调函数，默认还没登录所以返回 null
let tokenProvider: () => string | null = () => null
// 收到 401（通行证过期）时要触发的兜底动作（比如自动退出登录）
let unauthorizedHandler: (() => void) | null = null

// 把登录仓库的“取通行证方法”和“过期自动登出方法”注册进请求客户端
export function configureApiAuth(
  getToken: () => string | null,
  onUnauthorized?: () => void
): void {
  // 记下获取当前 JWT 通行证的函数
  tokenProvider = getToken
  // 记下遇到 401 时的处理函数
  unauthorizedHandler = onUnauthorized || null
}

// 每次发网络请求时可以额外传入的选项清单
export interface RequestOptions {
  // 请求动作类型（查、增、改、删）
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  // 要发给后端的数据内容（普通对象或上传文件用的 FormData）
  body?: unknown
  // 额外塞进请求头里的信息（比如防重提交的幂等键）
  headers?: Record<string, string>
  // 用来半路取消请求的“刹车信号”
  signal?: AbortSignal
  // 设为 true 表示公开接口，不需要附带登录通行证
  skipAuth?: boolean
  // 直接指定完整网址，跳过自动拼接基础地址
  absoluteUrl?: string
}

// 当后端返回报错时，把错误响应体仔细拆包并翻译成易懂的 ApiError
async function parseErrorResponse(response: Response): Promise<ApiError> {
  // 先准备一个空容器来接后端吐出来的错误详情
  let payload: Partial<ApiErrorPayload> = {}
  // 看看后端回的内容是不是 JSON 格式
  const contentType = response.headers.get('content-type') || ''
  // 尝试读取并解析响应正文，防止空包或乱码导致二次报错
  try {
    // 如果是 JSON 就直接按 JSON 解析
    if (contentType.includes('application/json')) {
      // 解析后端结构化错误包
      payload = (await response.json()) as Partial<ApiErrorPayload>
    } else {
      // 否则当纯文本读出来放到 message 字段里
      const text = await response.text()
      // 有文字内容才记下来
      if (text) payload = { message: text }
    }
  } catch {
    // 响应体读不出来也没关系，后面会用状态码兜底
  }

  // 打包成统一的 ApiError 对象返回，没有中文说明时按状态码给友好提示
  return new ApiError({
    // 优先用包里的状态码，没有就用 HTTP 响应自带的
    status: payload.status || response.status,
    // 英文错误摘要
    error: payload.error || response.statusText,
    // 业务错误代号
    code: payload.code,
    // 优先展示后端消息，否则把 401/403 翻译成通俗中文
    message:
      payload.message ||
      (response.status === 401
        ? '登录已过期，请重新登录'
        : response.status === 403
          ? '权限不足，无法执行此操作'
          : `请求失败 (${response.status})`),
    // 接口路径
    path: payload.path,
    // 表单字段级错误明细
    validationErrors: payload.validationErrors
  })
}

// 统一的“快递员”函数：负责给后端发 JSON/文件请求、自动带通行证、并解析结果
export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  // 拼出最终要访问的完整后端网址
  const url = options.absoluteUrl || `${getApiBaseUrl()}${path.startsWith('/') ? path : `/${path}`}`
  // 组装请求头，默认告诉后端“我想收 JSON 数据”
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...options.headers
  }

  // 除非明确跳过认证，否则把用户的登录通行证取出来
  const token = options.skipAuth ? null : tokenProvider()
  // 如果有通行证，就按 Bearer 规范贴在 Authorization 请求头上
  if (token) {
    // 贴上“通行证手环”
    headers.Authorization = `Bearer ${token}`
  }

  // 准备要寄出的包裹内容
  let body: BodyInit | undefined
  // 如果传的是文件表单（FormData），直接寄出去让浏览器自动填边界头
  if (options.body instanceof FormData) {
    // 保持 FormData 原样
    body = options.body
  // 否则只要传了数据，就转成 JSON 字符串寄给后端
  } else if (options.body !== undefined) {
    // 告诉后端包裹里装的是 JSON
    headers['Content-Type'] = 'application/json'
    // 把 JavaScript 对象序列化成 JSON 文本
    body = JSON.stringify(options.body)
  }

  // 正式调用浏览器 fetch 把请求发往后端并等回信
  const response = await fetch(url, {
    method: options.method || 'GET',
    headers,
    body,
    signal: options.signal
  })

  // 如果后端返回非 2xx 状态码，说明这次请求没成功
  if (!response.ok) {
    // 先把报错信息整理好
    const err = await parseErrorResponse(response)
    // 如果是 401 登录过期（且不是公开接口），立刻触发自动登出清理
    if (response.status === 401 && !options.skipAuth && unauthorizedHandler) {
      // 通知登录管家清空失效的通行证
      unauthorizedHandler()
    }
    // 把整理好的错误抛给页面去弹窗提醒
    throw err
  }

  // 204 表示“操作成功但没有返回内容”（常见于删除接口）
  if (response.status === 204) {
    // 直接返回空值结束
    return undefined as T
  }

  // 先把回信当纯文本读出来，防止空内容调用 JSON.parse 崩溃
  const text = await response.text()
  // 如果后端真的什么文字都没回，就返回空值
  if (!text) {
    // 返回 undefined
    return undefined as T
  }

  // 把 JSON 字符串解析成指定类型的对象交给调用方
  return JSON.parse(text) as T
}

// 一条从 SSE 流式管道里拼好的完整事件结构
export interface ParsedSseEvent {
  // 事件名字（比如 status、citations、token、done）
  event: string
  // 事件携带的数据正文（通常是 JSON 字符串）
  data: string
  // 可选的事件序号编号
  id?: string
}

// 有记忆的流式拆包器（SSE 解析器）：哪怕网络把一句话截成两半发来，也能严丝合缝拼回完整事件
export class SseStreamParser {
  // 暂存还没遇到换行符的半截文字
  private buffer = ''
  // 当前正在组装的事件名称，默认叫 message
  private currentEvent = 'message'
  // 当前事件收集到的所有 data 行
  private dataLines: string[] = []
  // 当前事件的可选编号
  private currentId: string | undefined

  // 往解析器里喂一小段新收到的文字，吐出所有已经拼完整的事件
  feed(chunk: string): ParsedSseEvent[] {
    // 把新到的碎片粘到缓冲区尾巴上
    this.buffer += chunk
    // 准备一个数组装这一批拼好的完整事件
    const events: ParsedSseEvent[] = []
    // 查找第一个换行符的位置
    let newlineIdx = this.buffer.indexOf('\n')

    // 只要缓冲区里还有完整的行，就一行一行切出来处理
    while (newlineIdx !== -1) {
      // 切出当前这一行
      let line = this.buffer.slice(0, newlineIdx)
      // 把已经切走的那一行从缓冲区删掉
      this.buffer = this.buffer.slice(newlineIdx + 1)
      // 如果是 Windows 风格的 \r\n 换行，顺手把末尾 \r 去掉
      if (line.endsWith('\r')) {
        // 裁掉行尾的回车符
        line = line.slice(0, -1)
      }

      // SSE 协议里“空行”代表一条事件说完啦，立刻打包发送
      if (line === '') {
        // 把攒好的字段组装成一个事件
        const flushed = this.dispatch()
        // 确实有内容就放进结果列表
        if (flushed) events.push(flushed)
      // 以冒号开头的行是 SSE 注释（常用来发心跳），不是注释才解析字段
      } else if (!line.startsWith(':')) {
        // 解析 event / data / id 这些字段行
        this.processField(line)
      }

      // 继续找下一行的换行符位置
      newlineIdx = this.buffer.indexOf('\n')
    }

    // 把这轮拆出的完整事件全部交出去
    return events
  }

  // 水管关掉时调用：把缓冲区里最后剩下的一丁点尾巴也全部吐出来
  flush(): ParsedSseEvent[] {
    // 准备装收尾事件的数组
    const events: ParsedSseEvent[] = []
    // 如果缓冲区里还残留没换行的最后一行，先补处理掉
    if (this.buffer.length > 0) {
      // 去掉可能残留的 \r 符号
      const line = this.buffer.endsWith('\r') ? this.buffer.slice(0, -1) : this.buffer
      // 清空缓冲区
      this.buffer = ''
      // 只要不是空行也不是注释行，就解析它
      if (line && !line.startsWith(':')) {
        // 解析最后这一行字段
        this.processField(line)
      }
    }
    // 把攒着的最后一条事件发出去
    const flushed = this.dispatch()
    // 有事件就装进结果数组
    if (flushed) events.push(flushed)
    // 返回收尾吐出的事件
    return events
  }

  // 按“字段名: 值”的规则拆解单行 SSE 文本
  private processField(line: string): void {
    // 找到第一个冒号的位置
    const colonIdx = line.indexOf(':')
    // 冒号前面是字段名（没冒号就整行当字段名）
    const field = colonIdx === -1 ? line : line.slice(0, colonIdx)
    // 冒号后面是字段值
    let value = colonIdx === -1 ? '' : line.slice(colonIdx + 1)
    // 按 SSE 规范，冒号后面如果紧跟一个空格要去掉
    if (value.startsWith(' ')) {
      // 剥掉开头那一个空格
      value = value.slice(1)
    }

    // 记录事件类型名（比如 token、status）
    if (field === 'event') {
      // 没写名字时退回默认 message
      this.currentEvent = value || 'message'
    // 收集一行数据正文
    } else if (field === 'data') {
      // 推进数据行数组（支持多行 data 拼接）
      this.dataLines.push(value)
    // 记录可选事件编号
    } else if (field === 'id') {
      // 存下事件 id
      this.currentId = value
    }
  }

  // 把攒好的一批字段打包成一个事件对象，并重置草稿本准备接下一条
  private dispatch(): ParsedSseEvent | null {
    // 如果一条 data 都没有，说明是空事件，重置后返回 null
    if (this.dataLines.length === 0) {
      // 重置事件名和编号
      this.currentEvent = 'message'
      this.currentId = undefined
      // 没有可派发的事件
      return null
    }
    // 拼出完整事件，多行 data 用换行符连起来
    const evt: ParsedSseEvent = {
      event: this.currentEvent || 'message',
      data: this.dataLines.join('\n'),
      ...(this.currentId !== undefined ? { id: this.currentId } : {})
    }
    // 清空临时状态，迎接下一条事件
    this.currentEvent = 'message'
    this.dataLines = []
    this.currentId = undefined
    // 把打包好的事件返回出去
    return evt
  }
}

// 接收流式事件时的回调接口定义
export interface StreamHandlers {
  // 每收到一条完整 SSE 事件就会调用一次这个函数
  onEvent: (event: string, data: unknown, raw: string) => void
}

// 像接水管一样，用 POST 发起流式请求，一段一段实时接收后端吐出来的 AI 打字流（SSE）
export async function streamSsePost(
  path: string,
  payload: unknown,
  handlers: StreamHandlers,
  options: { signal?: AbortSignal; headers?: Record<string, string> } = {}
): Promise<void> {
  // 拼出流式接口的完整地址
  const url = `${getApiBaseUrl()}${path.startsWith('/') ? path : `/${path}`}`
  // 设置请求头：告诉后端我要收事件流，发出去的是 JSON
  const headers: Record<string, string> = {
    Accept: 'text/event-stream',
    'Content-Type': 'application/json',
    ...options.headers
  }
  // 取出当前登录通行证
  const token = tokenProvider()
  // 有通行证就带上，让后端知道是谁在问 AI
  if (token) {
    // 贴上 Bearer 认证头
    headers.Authorization = `Bearer ${token}`
  }

  // 向后端发起 POST 请求并拿到响应流
  const response = await fetch(url, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
    signal: options.signal
  })

  // 如果还没开始吐字就报错了，解析错误并抛出
  if (!response.ok) {
    // 解析后端返回的错误详情
    const err = await parseErrorResponse(response)
    // 遇到 401 通行证过期就自动退出登录
    if (response.status === 401 && unauthorizedHandler) {
      // 执行未授权兜底回调
      unauthorizedHandler()
    }
    // 抛给聊天管家处理
    throw err
  }

  // 少数老环境或测试桩没有流式 body 时，直接一次性读完再拆事件
  if (!response.body) {
    // 一次性读出全部响应文本
    const text = await response.text()
    // 创建 SSE 拆包器
    const parser = new SseStreamParser()
    // 把所有拆出来的事件逐条送进回调
    for (const ev of [...parser.feed(text), ...parser.flush()]) {
      // 派发单条事件
      emitParsedEvent(ev, handlers)
    }
    // 全部派发完直接结束
    return
  }

  // 从响应水管里拿到逐块读取器
  const reader = response.body.getReader()
  // 创建 UTF-8 文字解码器，把二进制字节翻译回中文和英文
  const decoder = new TextDecoder('utf-8')
  // 创建 SSE 增量解析器
  const parser = new SseStreamParser()

  // 循环不停从水管里接水，直到后端把流关掉为止
  try {
    // 持续读取下一个数据块
    while (true) {
      // 等待下一小块字节数据到达
      const { value, done } = await reader.read()
      // done 为 true 说明后端已经把话说完、关闭水管了
      if (done) break
      // 用 stream 模式解码，避免一个汉字被切成两半时出现乱码
      const text = decoder.decode(value, { stream: true })
      // 把新解出的文字喂进拆包器，每拼出完整事件就立刻通知界面
      for (const ev of parser.feed(text)) {
        // 派发给聊天页面实时渲染
        emitParsedEvent(ev, handlers)
      }
    }
    // 把解码器里可能还憋着的最后一点字节尾巴吐干净
    const tail = decoder.decode()
    // 有尾巴文字就继续喂给解析器
    if (tail) {
      // 派发尾巴里拼出的事件
      for (const ev of parser.feed(tail)) {
        // 派发单条事件
        emitParsedEvent(ev, handlers)
      }
    }
    // 最后清空解析器缓冲，确保最后一条 done 事件不会漏掉
    for (const ev of parser.flush()) {
      // 派发收尾事件
      emitParsedEvent(ev, handlers)
    }
  } finally {
    // 不管成功还是中途取消，最后都要释放读取器锁防止内存泄露
    reader.releaseLock()
  }
}

// 把一条拆好的 SSE 事件里的 data 试着转成 JSON 对象，再交给外面处理
function emitParsedEvent(ev: ParsedSseEvent, handlers: StreamHandlers): void {
  // 默认先当原始字符串存着
  let parsed: unknown = ev.data
  // 尝试把 data 解析成 JSON 对象
  try {
    // 大多数事件（如 citations、done）都是 JSON 格式
    parsed = JSON.parse(ev.data)
  } catch {
    // 如果本来就是纯文字 token，就安心保留原字符串
  }
  // 通知监听器：什么事件来了、解析后的数据和原始文字是什么
  handlers.onEvent(ev.event, parsed, ev.data)
}
