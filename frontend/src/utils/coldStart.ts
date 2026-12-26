import { ApiError } from '@/api/client'

export const COLD_START_SLOW_THRESHOLD_MS = 2500
export const COLD_START_POLL_INTERVAL_MS = 4000
export const COLD_START_MAX_AUTH_RETRIES = 2
export const COLD_START_RETRY_DELAY_MS = 4000

/**
 * Returns true when an error looks like a transient cloud cold-start / spin-up
 * error (Render Free Tier 502/503/504 gateway response or fetch network error).
 */
export function isTransientColdStartError(err: unknown): boolean {
  if (err instanceof ApiError) {
    if (err.code === 'AI_NOT_CONFIGURED') return false
    return err.status === 502 || err.status === 503 || err.status === 504 || err.status === 0
  }
  if (err instanceof TypeError) {
    return true
  }
  if (err instanceof DOMException && err.name === 'TimeoutError') {
    return true
  }
  return false
}

export interface ColdStartRetryOptions {
  maxRetries?: number
  retryDelayMs?: number
  onRetry?: (attempt: number, maxRetries: number, error: unknown) => void
  shouldAbort?: () => boolean
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/**
 * Runs an auth request with bounded automatic retries on transient cold-start errors.
 * Non-transient errors (e.g. 400 validation, 401 wrong password, 409 conflict) fail fast.
 */
export async function withColdStartRetry<T>(
  action: () => Promise<T>,
  options: ColdStartRetryOptions = {}
): Promise<T> {
  const maxRetries = options.maxRetries ?? COLD_START_MAX_AUTH_RETRIES
  const retryDelayMs = options.retryDelayMs ?? COLD_START_RETRY_DELAY_MS

  let attempt = 0
  while (true) {
    try {
      return await action()
    } catch (err) {
      if (!isTransientColdStartError(err) || attempt >= maxRetries || options.shouldAbort?.()) {
        throw err
      }
      attempt += 1
      options.onRetry?.(attempt, maxRetries, err)
      await delay(retryDelayMs)
      if (options.shouldAbort?.()) {
        throw err
      }
    }
  }
}
