// 把冰冷的文件字节数换成人类一眼能看懂的 B / KB / MB / GB
export function formatBytes(bytes?: number | null): string {
  // 没数值、不是数字或小于 0 时，显示一条短横线占位
  if (bytes == null || Number.isNaN(bytes) || bytes < 0) return '—'
  // 小于 1024 直接按字节显示
  if (bytes < 1024) return `${bytes} B`
  // 换算成千字节（KB）
  const kb = bytes / 1024
  // 小于 1024 KB 就保留 1 位小数显示 KB
  if (kb < 1024) return `${kb.toFixed(1)} KB`
  // 换算成兆字节（MB）
  const mb = kb / 1024
  // 小于 1024 MB 就保留 2 位小数显示 MB
  if (mb < 1024) return `${mb.toFixed(2)} MB`
  // 更大的文件换算成 GB 并保留 2 位小数
  return `${(mb / 1024).toFixed(2)} GB`
}

// 把耗时毫秒数格式化成更直观的 ms 或 s
export function formatLatency(ms?: number | null): string {
  // 没有耗时数据时显示短横线
  if (ms == null || Number.isNaN(ms)) return '—'
  // 不到 1 秒就四舍五入显示毫秒
  if (ms < 1000) return `${Math.round(ms)} ms`
  // 满 1 秒就换算成秒，保留 2 位小数
  return `${(ms / 1000).toFixed(2)} s`
}

// 把检索相关度分数统一保留 3 位小数（比如 0.875）
export function formatScore(score?: number | null): string {
  // 分数为空或无效时显示短横线
  if (score == null || Number.isNaN(score)) return '—'
  // 固定保留 3 位小数，方便对齐比较
  return score.toFixed(3)
}

// 把大模型花掉的美元金额格式化成清晰的美元数字
export function formatCostUsd(cost?: number | null): string {
  // 没传费用或不是数字时显示 $0.0000
  if (cost == null || Number.isNaN(cost)) return '$0.0000'
  // 费用为 0 也统一显示 4 位小数
  if (cost === 0) return '$0.0000'
  // 不到 1 美分时保留 4 位小数，防止微小花销被吞成 0
  if (cost < 0.01) return `$${cost.toFixed(4)}`
  // 超过 1 美分保留 3 位小数
  return `$${cost.toFixed(3)}`
}

// 把后端传来的时间字符串转成“年/月/日 时:分:秒”的中文格式
export function formatDateTime(value?: string | null): string {
  // 没时间字符串时显示短横线
  if (!value) return '—'
  // 解析成日期对象
  const d = new Date(value)
  // 如果解析不出来（非法日期），原样返回不报错
  if (Number.isNaN(d.getTime())) return value
  // 用中国地区 24 小时制格式把时间排整齐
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

// 把时间变成更亲切的“刚刚 / 5 分钟前 / 2 天前”说法
export function formatRelativeTime(value?: string | null): string {
  // 空值直接返回空字符串
  if (!value) return ''
  // 解析成日期对象
  const d = new Date(value)
  // 解析失败就原样显示
  if (Number.isNaN(d.getTime())) return value
  // 算一算距今已经过去了多少秒
  const diffSec = Math.floor((Date.now() - d.getTime()) / 1000)
  // 1 分钟以内统称“刚刚”
  if (diffSec < 60) return '刚刚'
  // 1 小时以内显示几分钟前
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)} 分钟前`
  // 1 天以内显示几小时前
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)} 小时前`
  // 7 天以内显示几天前
  if (diffSec < 86400 * 7) return `${Math.floor(diffSec / 86400)} 天前`
  // 超过一周就直接显示年月日日期
  return formatDateTime(value).slice(0, 10)
}

// 生成“防手抖重复提交”的唯一凭证（幂等键），连点两次按钮只算一次
export function generateIdempotencyKey(prefix = 'eka'): string {
  // 如果浏览器支持加密级 UUID 生成器，优先用它最安全
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    // 拼上业务前缀和随机 UUID
    return `${prefix}-${crypto.randomUUID()}`
  }
  // 旧环境兜底：用当前毫秒时间加随机字母数字拼一个唯一号
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

// 把文档访问权限英文代号翻译成中文标签
export function accessLevelLabel(level?: string): string {
  // 按不同权限等级返回对应的中文说明
  switch (level) {
    // 公司里所有员工都能看
    case 'ALL_EMPLOYEES':
      return '全员可见'
    // 只有财务部和管理员能看
    case 'FINANCE':
      return '仅财务 / 管理员'
    // 最高机密，只给管理员看
    case 'ADMIN_ONLY':
      return '仅管理员'
    // 遇到不认识的代号就直接原样显示或写“未知”
    default:
      return level || '未知'
  }
}

// 把部门英文代号翻译成中文部门名
export function departmentLabel(dept?: string): string {
  // 按部门枚举匹配对应的中文名字
  switch (dept) {
    // 综合部门
    case 'GENERAL':
      return '综合部门'
    // 财务部
    case 'FINANCE':
      return '财务部'
    // 人力资源部
    case 'HR':
      return '人力资源部'
    // 法务部
    case 'LEGAL':
      return '法务部'
    // 售后支持部
    case 'SUPPORT':
      return '售后支持部'
    // 研发工程部
    case 'ENGINEERING':
      return '研发工程部'
    // 其他未列出的部门原样返回
    default:
      return dept || 'GENERAL'
  }
}

// 把 AI 智能体状态机的英文站点名翻译成小朋友也能懂的中文进度
export function agentStateLabel(state?: string): string {
  // 根据状态机当前停靠的站点返回中文标签
  switch (state) {
    // 刚建好任务单
    case 'CREATED':
      return '已创建'
    // 正在动脑筋想先查书还是调工具
    case 'PLANNING':
      return '规划意图'
    // 调工具前先检查参数填得对不对
    case 'TOOL_VALIDATION':
      return '校验工具参数'
    // 正在去知识库翻找相关资料
    case 'RETRIEVING':
      return '检索知识库'
    // 正在运行计算器等外部工具
    case 'TOOL_EXECUTING':
      return '执行工具'
    // 遇到敏感操作，暂停等管理员点头
    case 'AWAITING_APPROVAL':
      return '等待人工审批'
    // 正在把查到的证据写成带角标的回答
    case 'SYNTHESIZING':
      return '生成带引用回答'
    // 全部步骤圆满完成
    case 'COMPLETED':
      return '已完成'
    // 被用户手动按下停止键中断了
    case 'INTERRUPTED':
      return '已中断'
    // 中途出错没跑完
    case 'FAILED':
      return '执行失败'
    // 其他未知状态默认显示“处理中”
    default:
      return state || '处理中'
  }
}

// 把文档上传后的处理进度英文代号翻译成中文状态
export function documentStatusLabel(status?: string): string {
  // 按文档流水线的不同阶段返回中文名称
  switch (status) {
    // 刚上传，在队列里等着开工
    case 'PENDING':
      return '排队中'
    // 正在把 PDF/Word 里的文字抽出来
    case 'PARSING':
      return '解析文档'
    // 正在把长文章切成一段段小知识卡片
    case 'CHUNKING':
      return '语义分块'
    // 正在把每段文字转成坐标存进向量库
    case 'EMBEDDING':
      return '向量化索引'
    // 全部建好，可以随时被 AI 搜到
    case 'READY':
      return '已就绪'
    // 解析或向量化中途出了错
    case 'FAILED':
      return '处理失败'
    // 不认识的状态兜底显示“未知”
    default:
      return status || '未知'
  }
}
