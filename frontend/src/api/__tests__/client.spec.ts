import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiError,
  SseStreamParser,
  apiRequest,
  configureApiAuth,
  getHealthUrl,
  streamSsePost
} from '@/api/client'

describe('API client & SSE parser', () => {
  beforeEach(() => {
    configureApiAuth(() => null)
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('derives /api/health URL cleanly from /api/v1 base URL', () => {
    const healthUrl = getHealthUrl()
    expect(healthUrl).toMatch(/\/api\/health$/)
  })

  it('parses chunked SSE frames across arbitrary boundaries and CRLF', () => {
    const parser = new SseStreamParser()
    const chunk1 = ': keep-alive\r\nevent: status\r\ndata: {"state":"RETRIEV'
    const chunk2 = 'ING","runId":"r1"}\r\n\r\nevent: token\ndata: {"delta":"650元"}\n\n'
    const chunk3 = 'event: done\ndata: {"state":"COMPLETED","grounded":true}'

    const ev1 = parser.feed(chunk1)
    expect(ev1).toEqual([])

    const ev2 = parser.feed(chunk2)
    expect(ev2).toHaveLength(2)
    expect(ev2[0]).toEqual({
      event: 'status',
      data: '{"state":"RETRIEVING","runId":"r1"}'
    })
    expect(ev2[1]).toEqual({
      event: 'token',
      data: '{"delta":"650元"}'
    })

    const ev3 = [...parser.feed(chunk3), ...parser.flush()]
    expect(ev3).toHaveLength(1)
    expect(ev3[0].event).toBe('done')
    expect(JSON.parse(ev3[0].data)).toEqual({ state: 'COMPLETED', grounded: true })
  })

  it('attaches Bearer token and parses structured ApiError validationErrors', async () => {
    const onUnauthorized = vi.fn()
    configureApiAuth(() => 'jwt-token-123', onUnauthorized)

    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          status: 400,
          code: 'VALIDATION_ERROR',
          message: 'Invalid payload',
          validationErrors: { email: 'must be a valid email' }
        }),
        { status: 400, headers: { 'Content-Type': 'application/json' } }
      )
    )

    await expect(
      apiRequest('/workspace/users', {
        method: 'POST',
        body: { email: 'bad' },
        headers: { 'Idempotency-Key': 'idem-1' }
      })
    ).rejects.toThrowError(ApiError)

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toContain('/workspace/users')
    const headers = init?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer jwt-token-123')
    expect(headers['Idempotency-Key']).toBe('idem-1')
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('triggers unauthorized handler on 401 responses for protected endpoints', async () => {
    const onUnauthorized = vi.fn()
    configureApiAuth(() => 'expired-jwt', onUnauthorized)

    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ status: 401, message: 'Expired' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' }
      })
    )

    await expect(apiRequest('/documents')).rejects.toThrow(ApiError)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })

  it('streams SSE POST responses end-to-end with ReadableStream', async () => {
    const encoder = new TextEncoder()
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(encoder.encode('event: status\ndata: {"state":"PLANNING","runId":"run-1"}\n\n'))
        controller.enqueue(encoder.encode('event: token\ndata: {"delta":"一线城市650元/晚"}\n\n'))
        controller.enqueue(
          encoder.encode('event: done\ndata: {"runId":"run-1","state":"COMPLETED","grounded":true}\n\n')
        )
        controller.close()
      }
    })

    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(stream, {
        status: 200,
        headers: { 'Content-Type': 'text/event-stream' }
      })
    )

    const received: Array<{ event: string; data: unknown }> = []
    await streamSsePost('/chat/stream', { message: '差旅标准' }, {
      onEvent(event, data) {
        received.push({ event, data })
      }
    })

    expect(received).toHaveLength(3)
    expect(received[0].event).toBe('status')
    expect(received[1].data).toEqual({ delta: '一线城市650元/晚' })
    expect(received[2].event).toBe('done')
  })
})
