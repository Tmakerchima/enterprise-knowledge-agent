import type { DocumentItem } from '@/types/api'

const KNOWN_COMPANIES: Array<{ pattern: RegExp; label: string }> = [
  { pattern: /\bgitlab\b/i, label: 'GitLab' },
  { pattern: /\b(basecamp|37signals)\b/i, label: 'Basecamp / 37signals' },
  { pattern: /\bgoogle\b/i, label: 'Google' },
  { pattern: /\bapple\b/i, label: 'Apple' },
  { pattern: /\bmicrosoft\b/i, label: 'Microsoft' },
  { pattern: /\bnetflix\b/i, label: 'Netflix' },
  { pattern: /\bamazon\b/i, label: 'Amazon' },
  { pattern: /\batlassian\b/i, label: 'Atlassian' },
  { pattern: /\bposthog\b/i, label: 'PostHog' },
  { pattern: /\bgithub\b/i, label: 'GitHub' },
  { pattern: /\bstripe\b/i, label: 'Stripe' },
  { pattern: /\bsourcegraph\b/i, label: 'Sourcegraph' },
  { pattern: /\bmattermost\b/i, label: 'Mattermost' },
  { pattern: /\bvalve\b/i, label: 'Valve' },
  { pattern: /(星辰智联|starlink)/i, label: '星辰智联科技' }
]

const CATEGORY_LABELS: Record<string, string> = {
  GENERAL: '综合制度',
  HR: '人力资源与员工手册',
  HR_HANDBOOK: '员工手册与人事制度',
  PEOPLE: '人才发展与组织管理',
  BENEFITS: '薪酬福利与休假',
  TRAVEL: '差旅与费用报销',
  TRAVEL_EXPENSE: '差旅与费用报销',
  FINANCE: '财务与采购规范',
  PROCUREMENT: '采购与供应商管理',
  SUPPORT: '客户支持与售后 SLA',
  LEGAL: '合同法务与合规治理',
  COMPLIANCE: '商业行为与合规',
  GOVERNANCE: '企业治理与法务',
  SECURITY: '信息安全与权限管理',
  INFOSEC: '信息安全与零信任',
  ENGINEERING: '研发规范与代码评审',
  CULTURE: '企业文化与价值观',
  VALUES: '企业文化与价值观',
  REMOTE: '远程协作与运营',
  OPERATIONS: '运营与应急响应',
  INCIDENT: '事故与应急管理'
}

/**
 * Extracts a normalized enterprise/company provenance label from real workspaceName first,
 * falling back to document title or filename heuristics when workspaceName is absent.
 */
export function extractCompanyName(doc: {
  workspaceName?: string | null
  title?: string | null
  fileName?: string | null
}): string {
  const wsName = (doc.workspaceName || '').trim()
  if (wsName) {
    return wsName
  }
  const title = (doc.title || '').trim()
  const fileName = (doc.fileName || '').trim()

  // 1. Check bracketed prefix in title, e.g. "[GitLab 官方企业手册] ..." or "【Google ...】..."
  const bracketMatch = title.match(/^[[【]([^\]】]+)[\]】]/)
  const bracketText = bracketMatch?.[1]?.trim() || ''

  for (const source of [bracketText, title, fileName]) {
    if (!source) continue
    for (const entry of KNOWN_COMPANIES) {
      if (entry.pattern.test(source)) {
        return entry.label
      }
    }
  }

  // 2. Built-in StarLink Tech Chinese policy filenames (01-employee-handbook.md .. 05-contract-management-policy.md)
  if (/^0[1-5]-(employee-handbook|travel-reimbursement|finance-expense|product-aftersales|contract-management)/i.test(fileName)) {
    return '星辰智联科技'
  }

  // 3. Fallback to first token inside bracketed header if present
  if (bracketText) {
    const firstToken = bracketText.split(/[\s/·|—-]+/)[0]?.trim()
    if (firstToken && firstToken.length <= 24) {
      return firstToken
    }
  }

  return '企业知识库文档'
}

export function categoryLabel(category?: string | null): string {
  if (!category) return '未分类'
  const key = category.trim().toUpperCase().replace(/[\s-]+/g, '_')
  return CATEGORY_LABELS[key] || category.trim()
}

export interface CompanyBreakdown {
  company: string
  workspaceId?: string
  documentCount: number
  readyCount: number
  chunkCount: number
  categories: string[]
}

export interface CategoryBreakdown {
  category: string
  label: string
  documentCount: number
  chunkCount: number
}

export interface CorpusProvenanceSummary {
  totalDocuments: number
  totalChunks: number
  uniqueCompanies: number
  uniqueCategories: number
  byCompany: CompanyBreakdown[]
  byCategory: CategoryBreakdown[]
}

export function summarizeCorpusProvenance(docs: DocumentItem[]): CorpusProvenanceSummary {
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
  const categoryMap = new Map<string, { documentCount: number; chunkCount: number }>()

  let totalChunks = 0

  for (const doc of docs) {
    const chunks = doc.chunkCount || 0
    totalChunks += chunks

    const company = extractCompanyName(doc)
    let cEntry = companyMap.get(company)
    if (!cEntry) {
      cEntry = {
        workspaceId: doc.workspaceId,
        documentCount: 0,
        readyCount: 0,
        chunkCount: 0,
        categories: new Set()
      }
      companyMap.set(company, cEntry)
    } else if (!cEntry.workspaceId && doc.workspaceId) {
      cEntry.workspaceId = doc.workspaceId
    }
    cEntry.documentCount += 1
    if (doc.status === 'READY') cEntry.readyCount += 1
    cEntry.chunkCount += chunks

    const cat = (doc.category || 'GENERAL').trim() || 'GENERAL'
    cEntry.categories.add(cat)

    let catEntry = categoryMap.get(cat)
    if (!catEntry) {
      catEntry = { documentCount: 0, chunkCount: 0 }
      categoryMap.set(cat, catEntry)
    }
    catEntry.documentCount += 1
    catEntry.chunkCount += chunks
  }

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

  const byCategory: CategoryBreakdown[] = Array.from(categoryMap.entries())
    .map(([category, v]) => ({
      category,
      label: categoryLabel(category),
      documentCount: v.documentCount,
      chunkCount: v.chunkCount
    }))
    .sort((a, b) => b.chunkCount - a.chunkCount || b.documentCount - a.documentCount || a.category.localeCompare(b.category))

  return {
    totalDocuments: docs.length,
    totalChunks,
    uniqueCompanies: byCompany.length,
    uniqueCategories: byCategory.length,
    byCompany,
    byCategory
  }
}
