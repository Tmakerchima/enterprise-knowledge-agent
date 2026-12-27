// 引入文档条目的类型说明书
import type { DocumentItem } from '@/types/api'

// 常见名企名字的识别规则表：用来从标题或文件名里认出文档出自哪家公司
const KNOWN_COMPANIES: Array<{ pattern: RegExp; label: string }> = [
  // 识别 GitLab 官方手册
  { pattern: /\bgitlab\b/i, label: 'GitLab' },
  // 识别 Basecamp 或 37signals 员工手册
  { pattern: /\b(basecamp|37signals)\b/i, label: 'Basecamp / 37signals' },
  // 识别 Google 资料
  { pattern: /\bgoogle\b/i, label: 'Google' },
  // 识别 Apple 资料
  { pattern: /\bapple\b/i, label: 'Apple' },
  // 识别 Microsoft 资料
  { pattern: /\bmicrosoft\b/i, label: 'Microsoft' },
  // 识别 Netflix 文化手册
  { pattern: /\bnetflix\b/i, label: 'Netflix' },
  // 识别 Amazon 资料
  { pattern: /\bamazon\b/i, label: 'Amazon' },
  // 识别 Atlassian 资料
  { pattern: /\batlassian\b/i, label: 'Atlassian' },
  // 识别 PostHog 公开手册
  { pattern: /\bposthog\b/i, label: 'PostHog' },
  // 识别 GitHub 资料
  { pattern: /\bgithub\b/i, label: 'GitHub' },
  // 识别 Stripe 资料
  { pattern: /\bstripe\b/i, label: 'Stripe' },
  // 识别 Sourcegraph 手册
  { pattern: /\bsourcegraph\b/i, label: 'Sourcegraph' },
  // 识别 Mattermost 手册
  { pattern: /\bmattermost\b/i, label: 'Mattermost' },
  // 识别 Valve 员工手册
  { pattern: /\bvalve\b/i, label: 'Valve' },
  // 识别内置示例企业“星辰智联科技”
  { pattern: /(星辰智联|starlink)/i, label: '星辰智联科技' }
]

// 把英文文档分类代号翻译成容易看懂的中文分类名称
const CATEGORY_LABELS: Record<string, string> = {
  // 通用制度
  GENERAL: '综合制度',
  // 人事与员工手册
  HR: '人力资源与员工手册',
  // 员工手册子类
  HR_HANDBOOK: '员工手册与人事制度',
  // 人才与组织管理
  PEOPLE: '人才发展与组织管理',
  // 薪酬福利与假期
  BENEFITS: '薪酬福利与休假',
  // 差旅报销
  TRAVEL: '差旅与费用报销',
  // 差旅费用子类
  TRAVEL_EXPENSE: '差旅与费用报销',
  // 财务与采购
  FINANCE: '财务与采购规范',
  // 采购与供应商
  PROCUREMENT: '采购与供应商管理',
  // 客户售后支持
  SUPPORT: '客户支持与售后 SLA',
  // 合同法务合规
  LEGAL: '合同法务与合规治理',
  // 商业行为准则
  COMPLIANCE: '商业行为与合规',
  // 企业治理与法务
  GOVERNANCE: '企业治理与法务',
  // 信息安全与权限
  SECURITY: '信息安全与权限管理',
  // 信息安全与零信任
  INFOSEC: '信息安全与零信任',
  // 研发规范与代码审查
  ENGINEERING: '研发规范与代码评审',
  // 企业文化与价值观
  CULTURE: '企业文化与价值观',
  // 价值观别名
  VALUES: '企业文化与价值观',
  // 远程办公协作
  REMOTE: '远程协作与运营',
  // 日常运营与应急
  OPERATIONS: '运营与应急响应',
  // 故障与事故应急
  INCIDENT: '事故与应急管理'
}

// 猜出或提取一篇文档属于哪家公司：优先信真实的 workspaceName，没有再从标题和文件名里找线索
export function extractCompanyName(doc: {
  workspaceName?: string | null
  title?: string | null
  fileName?: string | null
}): string {
  // 第一优先：直接用后端给的真实公司工作区名称
  const wsName = (doc.workspaceName || '').trim()
  // 有真实公司名就直接返回，最准确
  if (wsName) {
    // 返回去除首尾空格后的公司名
    return wsName
  }
  // 清理标题文字备用
  const title = (doc.title || '').trim()
  // 清理文件名文字备用
  const fileName = (doc.fileName || '').trim()

  // 第二步：看看标题开头有没有像 [GitLab 官方手册] 或 【Google ...】 这样的括号标签
  const bracketMatch = title.match(/^[[【]([^\]】]+)[\]】]/)
  // 取出括号里面的文字内容
  const bracketText = bracketMatch?.[1]?.trim() || ''

  // 依次拿括号文字、完整标题和文件名去匹配上面的名企识别表
  for (const source of [bracketText, title, fileName]) {
    // 空字符串直接跳过
    if (!source) continue
    // 逐条比对名企关键词规则
    for (const entry of KNOWN_COMPANIES) {
      // 命中哪家公司就立刻返回它的标准名称
      if (entry.pattern.test(source)) {
        // 返回标准企业名
        return entry.label
      }
    }
  }

  // 第三步：识别项目内置的 5 份星辰智联中文政策文件（01-employee-handbook.md 等）
  if (/^0[1-5]-(employee-handbook|travel-reimbursement|finance-expense|product-aftersales|contract-management)/i.test(fileName)) {
    // 归属到默认示例企业“星辰智联科技”
    return '星辰智联科技'
  }

  // 第四步：如果标题开头带括号但没在名企表里，就取括号里的第一个词当作来源名
  if (bracketText) {
    // 按空格或分隔符切出第一段词
    const firstToken = bracketText.split(/[\s/·|—-]+/)[0]?.trim()
    // 长度合适（不超过 24 字）就当作公司名返回
    if (firstToken && firstToken.length <= 24) {
      // 返回提取出来的短名称
      return firstToken
    }
  }

  // 实在认不出来时，统一显示通用来源名
  return '企业知识库文档'
}

// 把分类代号转成中文显示名称（不认识的就原样展示）
export function categoryLabel(category?: string | null): string {
  // 没填分类时显示“未分类”
  if (!category) return '未分类'
  // 统一转成大写并把空格和连字符换成下划线，方便查字典
  const key = category.trim().toUpperCase().replace(/[\s-]+/g, '_')
  // 字典里有就返回中文，没有就原样返回去掉空格的原文字
  return CATEGORY_LABELS[key] || category.trim()
}

// 按公司汇总后的统计条目结构
export interface CompanyBreakdown {
  // 公司名称
  company: string
  // 对应的工作区编号（方便点进去筛选）
  workspaceId?: string
  // 这家公司总共有几篇文档
  documentCount: number
  // 已经索引就绪的文档数
  readyCount: number
  // 这家公司所有文档一共切出了多少条知识卡片
  chunkCount: number
  // 这家公司覆盖了哪些文档分类
  categories: string[]
}

// 按文档分类汇总后的统计条目结构
export interface CategoryBreakdown {
  // 原始分类代号（如 HR、FINANCE）
  category: string
  // 翻译后的中文分类名
  label: string
  // 该分类下的文档数量
  documentCount: number
  // 该分类下的总知识切片数
  chunkCount: number
}

// 整套企业知识库的来源分布大汇总（给总览页画分布图用）
export interface CorpusProvenanceSummary {
  // 参与统计的总文档数
  totalDocuments: number
  // 全部文档切出的总知识切片数
  totalChunks: number
  // 一共覆盖了多少家不同公司
  uniqueCompanies: number
  // 一共覆盖了多少个不同分类
  uniqueCategories: number
  // 按切片数从多到少排好队的公司分布榜单
  byCompany: CompanyBreakdown[]
  // 按切片数从多到少排好队的分类分布榜单
  byCategory: CategoryBreakdown[]
}

// 把文档列表按“公司”和“分类”两个维度归类算总数，并从多到少排好队
export function summarizeCorpusProvenance(docs: DocumentItem[]): CorpusProvenanceSummary {
  // 用 Map 账本按公司名累计文档数、切片数和分类集合
  const companyMap = new Map<
    string,
    {
      workspaceId?: string
      documentCount: number
      readyCount: number
      chunkCount: number
      categories: Set<string>
    }
  >()
  // 用 Map 账本按分类代号累计文档数和切片数
  const categoryMap = new Map<string, { documentCount: number; chunkCount: number }>()

  // 记录所有文档加起来的总切片数
  let totalChunks = 0

  // 一篇一篇扫描文档，把数据记进两本统计账本里
  for (const doc of docs) {
    // 取出这篇文档的切片数（没值按 0 算）
    const chunks = doc.chunkCount || 0
    // 累加进全局切片总数
    totalChunks += chunks

    // 提取这篇文档归属的公司名
    const company = extractCompanyName(doc)
    // 从公司账本里找这家公司的记录
    let cEntry = companyMap.get(company)
    // 第一次遇到这家公司就新建一条记录
    if (!cEntry) {
      // 初始化公司统计项
      cEntry = {
        workspaceId: doc.workspaceId,
        documentCount: 0,
        readyCount: 0,
        chunkCount: 0,
        categories: new Set()
      }
      // 放进公司账本
      companyMap.set(company, cEntry)
    // 如果之前没记到 workspaceId，这次有就补上
    } else if (!cEntry.workspaceId && doc.workspaceId) {
      // 补全公司工作区编号
      cEntry.workspaceId = doc.workspaceId
    }
    // 公司文档数加 1
    cEntry.documentCount += 1
    // 如果这篇已就绪，就绪数加 1
    if (doc.status === 'READY') cEntry.readyCount += 1
    // 累加这家公司的知识切片数
    cEntry.chunkCount += chunks

    // 规范化分类代号，空值统一归到 GENERAL
    const cat = (doc.category || 'GENERAL').trim() || 'GENERAL'
    // 把这个分类记进这家公司的分类集合
    cEntry.categories.add(cat)

    // 从分类账本里找这个分类的记录
    let catEntry = categoryMap.get(cat)
    // 第一次遇到这个分类就新建一条记录
    if (!catEntry) {
      // 初始化分类统计项
      catEntry = { documentCount: 0, chunkCount: 0 }
      // 放进分类账本
      categoryMap.set(cat, catEntry)
    }
    // 该分类文档数加 1
    catEntry.documentCount += 1
    // 累加该分类的知识切片数
    catEntry.chunkCount += chunks
  }

  // 把公司账本转成数组，按切片数降序、文档数降序、名字字母顺序排好
  const byCompany: CompanyBreakdown[] = Array.from(companyMap.entries())
    .map(([company, v]) => ({
      company,
      workspaceId: v.workspaceId,
      documentCount: v.documentCount,
      readyCount: v.readyCount,
      chunkCount: v.chunkCount,
      categories: Array.from(v.categories)
    }))
    .sort((a, b) => b.chunkCount - a.chunkCount || b.documentCount - a.documentCount || a.company.localeCompare(b.company))

  // 把分类账本转成数组，补上中文标签并按切片数从多到少排好
  const byCategory: CategoryBreakdown[] = Array.from(categoryMap.entries())
    .map(([category, v]) => ({
      category,
      label: categoryLabel(category),
      documentCount: v.documentCount,
      chunkCount: v.chunkCount
    }))
    .sort((a, b) => b.chunkCount - a.chunkCount || b.documentCount - a.documentCount || a.category.localeCompare(b.category))

  // 返回整理好的全套语料来源统计报告
  return {
    totalDocuments: docs.length,
    totalChunks,
    uniqueCompanies: byCompany.length,
    uniqueCategories: byCategory.length,
    byCompany,
    byCategory
  }
}
