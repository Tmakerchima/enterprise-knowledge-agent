// 引入自定义的接口错误类，用来判断是不是服务器刚睡醒导致的临时报错
import { ApiError } from '@/api/client'

// 请求超过 2.5 秒还没回音，就提示用户“免费云服务器正在起床”
export const COLD_START_SLOW_THRESHOLD_MS = 2500
// 等待唤醒期间，每隔 4 秒敲门问一次后端醒了没有
export const COLD_START_POLL_INTERVAL_MS = 4000
// 登录或注册遇到服务器冷启动报错时，最多悄悄重试 2 次
export const COLD_START_MAX_AUTH_RETRIES = 2
// 每次重试前先耐心等 4 秒，给服务器一点开机时间
export const COLD_START_RETRY_DELAY_MS = 4000

// 判断一个错误是不是云端免费服务器“刚睡醒”引起的临时故障（如 502/503/504 或断网）
export function isTransientColdStartError(err: unknown): boolean {
  // 如果是后端返回的标准接口错误
  if (err instanceof ApiError) {
    // AI 密钥没配属于真实配置问题，不是冷启动，不要重试
    if (err.code === 'AI_NOT_CONFIGURED') return false
    // 502/503/504 或状态码 0 通常代表网关还没接通正在启动的后端
    return err.status === 502 || err.status === 503 || err.status === 504 || err.status === 0
  }
  // 浏览器 fetch 断网或连不上服务器时常抛出 TypeError，也算临时故障
  if (err instanceof TypeError) {
    // 判定为冷启动或瞬时网络错误
    return true
  }
  // 如果请求自己等超时了，也可能是服务器正在唤醒
  if (err instanceof DOMException && err.name === 'TimeoutError') {
    // 判定为临时超时，允许重试
    return true
  }
  // 其他错误（比如密码输错 401）都不是冷启动，直接返回 false
  return false
}

// 自动重试工具的可选配置项
export interface ColdStartRetryOptions {
  // 最多重试几次
  maxRetries?: number
  // 每次重试之间等多少毫秒
  retryDelayMs?: number
  // 每次准备重试时通知外面的回调函数（用来更新界面文字）
  onRetry?: (attempt: number, maxRetries: number, error: unknown) => void
  // 外部用来喊停的函数（比如用户已经离开页面了）
  shouldAbort?: () => boolean
}

// 做一个简单的“睡一会儿”小工具，等够指定毫秒再继续
function delay(ms: number): Promise<void> {
  // 用定时器包成 Promise，方便外面用 await 等它
  return new Promise((resolve) => setTimeout(resolve, ms))
}

// 给登录/注册等请求包一层“冷启动自动重试”保护壳，密码错等真实错误会立刻失败不瞎等
export async function withColdStartRetry<T>(
  action: () => Promise<T>,
  options: ColdStartRetryOptions = {}
): Promise<T> {
  // 没传最大次数就用默认的 2 次
  const maxRetries = options.maxRetries ?? COLD_START_MAX_AUTH_RETRIES
  // 没传等待间隔就用默认的 4 秒
  const retryDelayMs = options.retryDelayMs ?? COLD_START_RETRY_DELAY_MS

  // 记录当前已经重试了第几次
  let attempt = 0
  // 循环尝试执行，直到成功、次数用完或遇到真实错误
  while (true) {
    // 试着执行一次真正的请求
    try {
      // 如果请求成功，直接把结果交出去
      return await action()
    } catch (err) {
      // 如果不是冷启动错误、已经重试够次数、或外面喊停了，就把错误原样抛出去
      if (!isTransientColdStartError(err) || attempt >= maxRetries || options.shouldAbort?.()) {
        // 停止重试，把报错交给页面处理
        throw err
      }
      // 重试计数器加 1
      attempt += 1
      // 通知界面“正在进行第几次自动重试”
      options.onRetry?.(attempt, maxRetries, err)
      // 耐心等几秒，让云端服务器把引擎热起来
      await delay(retryDelayMs)
      // 等完再检查一次外面有没有喊停，防止页面关了还继续发请求
      if (options.shouldAbort?.()) {
        // 已经取消就直接把错误抛出去
        throw err
      }
    }
  }
}
