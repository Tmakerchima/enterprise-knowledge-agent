export function formatBytes(bytes?: number | null): string {
  if (bytes == null || Number.isNaN(bytes) || bytes < 0) return '—'
  if (bytes < 1024) return `${bytes} B`
  const kb = bytes / 1024
  if (kb < 1024) return `${kb.toFixed(1)} KB`
  const mb = kb / 1024
  if (mb < 1024) return `${mb.toFixed(2)} MB`
  return `${(mb / 1024).toFixed(2)} GB`
}

export function formatLatency(ms?: number | null): string {
  if (ms == null || Number.isNaN(ms)) return '—'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
}

export function formatScore(score?: number | null): string {
  if (score == null || Number.isNaN(score)) return '—'
  return score.toFixed(3)
}

export function formatCostUsd(cost?: number | null): string {
  if (cost == null || Number.isNaN(cost)) return '$0.0000'
  if (cost === 0) return '$0.0000'
  if (cost < 0.01) return `$${cost.toFixed(4)}`
  return `$${cost.toFixed(3)}`
}

export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false
  }).format(d)
}

export function formatRelativeTime(value?: string | null): string {
  if (!value) return ''
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  const diffSec = Math.floor((Date.now() - d.getTime()) / 1000)
  if (diffSec < 60) return '刚刚'
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)} 分钟前`
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)} 小时前`
  if (diffSec < 86400 * 7) return `${Math.floor(diffSec / 86400)} 天前`
  return formatDateTime(value).slice(0, 10)
}

export function generateIdempotencyKey(prefix = 'eka'): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}-${crypto.randomUUID()}`
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

export function accessLevelLabel(level?: string): string {
  switch (level) {
    case 'ALL_EMPLOYEES':
      return '全员可见'
    case 'FINANCE':
      return '仅财务 / 管理员'
    case 'ADMIN_ONLY':
      return '仅管理员'
    default:
      return level || '未知'
  }
}

export function departmentLabel(dept?: string): string {
  switch (dept) {
    case 'GENERAL':
      return '综合部门'
    case 'FINANCE':
      return '财务部'
    case 'HR':
      return '人力资源部'
    case 'LEGAL':
      return '法务部'
    case 'SUPPORT':
      return '售后支持部'
    case 'ENGINEERING':
      return '研发工程部'
    default:
      return dept || 'GENERAL'
  }
}

export function agentStateLabel(state?: string): string {
  switch (state) {
    case 'CREATED':
      return '已创建'
    case 'PLANNING':
      return '规划意图'
    case 'TOOL_VALIDATION':
      return '校验工具参数'
    case 'RETRIEVING':
      return '检索知识库'
    case 'TOOL_EXECUTING':
      return '执行工具'
    case 'AWAITING_APPROVAL':
      return '等待人工审批'
    case 'SYNTHESIZING':
      return '生成带引用回答'
    case 'COMPLETED':
      return '已完成'
    case 'INTERRUPTED':
      return '已中断'
    case 'FAILED':
      return '执行失败'
    default:
      return state || '处理中'
  }
}

export function documentStatusLabel(status?: string): string {
  switch (status) {
    case 'PENDING':
      return '排队中'
    case 'PARSING':
      return '解析文档'
    case 'CHUNKING':
      return '语义分块'
    case 'EMBEDDING':
      return '向量化索引'
    case 'READY':
      return '已就绪'
    case 'FAILED':
      return '处理失败'
    default:
      return status || '未知'
  }
}
