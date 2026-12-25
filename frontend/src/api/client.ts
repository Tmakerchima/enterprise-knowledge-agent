import type { ApiErrorPayload } from '@/types/api'

const DEFAULT_API_BASE = 'http://localhost:8080/api/v1'

export function getApiBaseUrl(): string {
  const configured = import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE
  return configured.replace(/\/+$/, '')
}

export function getHealthUrl(): string {
  const base = getApiBaseUrl()
  if (base.endsWith('/api/v1')) {
    return `${base.slice(0, -3)}/health`
  }
  if (base.endsWith('/v1')) {
    return `${base.slice(0, -3)}/health`
  }
  return `${base}/health`
}

export class ApiError extends Error {
  status: number
  code?: string
  validationErrors?: Record<string, string>
  path?: string

  constructor(payload: ApiErrorPayload) {
    super(payload.message || payload.error || `HTTP ${payload.status}`)
    this.name = 'ApiError'
    this.status = payload.status
    this.code = payload.code
    this.validationErrors = payload.validationErrors
    this.path = payload.path
  }
}

let tokenProvider: () => string | null = () => null
let unauthorizedHandler: (() => void) | null = null

export function configureApiAuth(
  getToken: () => string | null,
  onUnauthorized?: () => void
): void {
  tokenProvider = getToken
  unauthorizedHandler = onUnauthorized || null
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
  skipAuth?: boolean
  absoluteUrl?: string
}

async function parseErrorResponse(response: Response): Promise<ApiError> {
  let payload: Partial<ApiErrorPayload> = {}
  const contentType = response.headers.get('content-type') || ''
  try {
    if (contentType.includes('application/json')) {
      payload = (await response.json()) as Partial<ApiErrorPayload>
    } else {
      const text = await response.text()
      if (text) payload = { message: text }
    }
  } catch {
    // ignore body parse failure
  }

  return new ApiError({
    status: payload.status || response.status,
    error: payload.error || response.statusText,
    code: payload.code,
    message:
      payload.message ||
      (response.status === 401
        ? '登录已过期，请重新登录'
        : response.status === 403
          ? '权限不足，无法执行此操作'
          : `请求失败 (${response.status})`),
    path: payload.path,
    validationErrors: payload.validationErrors
  })
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const url = options.absoluteUrl || `${getApiBaseUrl()}${path.startsWith('/') ? path : `/${path}`}`
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...options.headers
  }

  const token = options.skipAuth ? null : tokenProvider()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  let body: BodyInit | undefined
  if (options.body instanceof FormData) {
    body = options.body
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(options.body)
  }

  const response = await fetch(url, {
    method: options.method || 'GET',
    headers,
    body,
    signal: options.signal
  })

  if (!response.ok) {
    const err = await parseErrorResponse(response)
    if (response.status === 401 && !options.skipAuth && unauthorizedHandler) {
      unauthorizedHandler()
    }
    throw err
  }

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  if (!text) {
    return undefined as T
  }

  return JSON.parse(text) as T
}

export interface ParsedSseEvent {
  event: string
  data: string
  id?: string
}

/**
 * Stateful incremental SSE parser compliant with the EventSource framing spec.
 * Handles arbitrary chunk splits, CRLF/LF line endings, multi-line `data:`, and comments.
 */
export class SseStreamParser {
  private buffer = ''
  private currentEvent = 'message'
  private dataLines: string[] = []
  private currentId: string | undefined

  feed(chunk: string): ParsedSseEvent[] {
    this.buffer += chunk
    const events: ParsedSseEvent[] = []
    let newlineIdx = this.buffer.indexOf('\n')

    while (newlineIdx !== -1) {
      let line = this.buffer.slice(0, newlineIdx)
      this.buffer = this.buffer.slice(newlineIdx + 1)
      if (line.endsWith('\r')) {
        line = line.slice(0, -1)
      }

      if (line === '') {
        const flushed = this.dispatch()
        if (flushed) events.push(flushed)
      } else if (!line.startsWith(':')) {
        this.processField(line)
      }

      newlineIdx = this.buffer.indexOf('\n')
    }

    return events
  }

  flush(): ParsedSseEvent[] {
    const events: ParsedSseEvent[] = []
    if (this.buffer.length > 0) {
      const line = this.buffer.endsWith('\r') ? this.buffer.slice(0, -1) : this.buffer
      this.buffer = ''
      if (line && !line.startsWith(':')) {
        this.processField(line)
      }
    }
    const flushed = this.dispatch()
    if (flushed) events.push(flushed)
    return events
  }

  private processField(line: string): void {
    const colonIdx = line.indexOf(':')
    const field = colonIdx === -1 ? line : line.slice(0, colonIdx)
    let value = colonIdx === -1 ? '' : line.slice(colonIdx + 1)
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }

    if (field === 'event') {
      this.currentEvent = value || 'message'
    } else if (field === 'data') {
      this.dataLines.push(value)
    } else if (field === 'id') {
      this.currentId = value
    }
  }

  private dispatch(): ParsedSseEvent | null {
    if (this.dataLines.length === 0) {
      this.currentEvent = 'message'
      this.currentId = undefined
      return null
    }
    const evt: ParsedSseEvent = {
      event: this.currentEvent || 'message',
      data: this.dataLines.join('\n'),
      ...(this.currentId !== undefined ? { id: this.currentId } : {})
    }
    this.currentEvent = 'message'
    this.dataLines = []
    this.currentId = undefined
    return evt
  }
}

export interface StreamHandlers {
  onEvent: (event: string, data: unknown, raw: string) => void
}

export async function streamSsePost(
  path: string,
  payload: unknown,
  handlers: StreamHandlers,
  options: { signal?: AbortSignal; headers?: Record<string, string> } = {}
): Promise<void> {
  const url = `${getApiBaseUrl()}${path.startsWith('/') ? path : `/${path}`}`
  const headers: Record<string, string> = {
    Accept: 'text/event-stream',
    'Content-Type': 'application/json',
    ...options.headers
  }
  const token = tokenProvider()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const response = await fetch(url, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
    signal: options.signal
  })

  if (!response.ok) {
    const err = await parseErrorResponse(response)
    if (response.status === 401 && unauthorizedHandler) {
      unauthorizedHandler()
    }
    throw err
  }

  if (!response.body) {
    const text = await response.text()
    const parser = new SseStreamParser()
    for (const ev of [...parser.feed(text), ...parser.flush()]) {
      emitParsedEvent(ev, handlers)
    }
    return
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  const parser = new SseStreamParser()

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      const text = decoder.decode(value, { stream: true })
      for (const ev of parser.feed(text)) {
        emitParsedEvent(ev, handlers)
      }
    }
    const tail = decoder.decode()
    if (tail) {
      for (const ev of parser.feed(tail)) {
        emitParsedEvent(ev, handlers)
      }
    }
    for (const ev of parser.flush()) {
      emitParsedEvent(ev, handlers)
    }
  } finally {
    reader.releaseLock()
  }
}

function emitParsedEvent(ev: ParsedSseEvent, handlers: StreamHandlers): void {
  let parsed: unknown = ev.data
  try {
    parsed = JSON.parse(ev.data)
  } catch {
    // keep raw string
  }
  handlers.onEvent(ev.event, parsed, ev.data)
}
