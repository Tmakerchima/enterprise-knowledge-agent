import { describe, expect, it } from 'vitest'
import { categoryLabel, extractCompanyName, summarizeCorpusProvenance } from '@/utils/corpusMeta'
import type { DocumentItem } from '@/types/api'

function makeDoc(partial: Partial<DocumentItem> & { id: string; title: string; fileName: string }): DocumentItem {
  return {
    fileSizeBytes: 10240,
    accessLevel: 'ALL_EMPLOYEES',
    status: 'READY',
    chunkCount: 20,
    category: 'GENERAL',
    createdAt: '2026-01-01T00:00:00Z',
    ...partial
  }
}

describe('corpusMeta provenance utilities', () => {
  it('extracts normalized company names from bracketed headers, filenames, and StarLink demo policies', () => {
    expect(
      extractCompanyName({
        workspaceName: 'Apple Inc.',
        title: '商业行为准则',
        fileName: 'policy.md'
      })
    ).toBe('Apple Inc.')

    expect(
      extractCompanyName({
        title: '[GitLab 官方企业手册] 差旅与费用报销制度',
        fileName: 'gitlab-travel-expense.md'
      })
    ).toBe('GitLab')

    expect(
      extractCompanyName({
        title: '[Basecamp 官方员工手册] 假期与福利',
        fileName: 'basecamp-vacations.md'
      })
    ).toBe('Basecamp / 37signals')

    expect(
      extractCompanyName({
        title: '[Google 商业行为准则] 利益冲突与礼品',
        fileName: 'google-code-of-conduct.md'
      })
    ).toBe('Google')

    expect(
      extractCompanyName({
        title: '星辰智联科技有限公司差旅管理与报销制度',
        fileName: '02-travel-reimbursement-policy.md'
      })
    ).toBe('星辰智联科技')
  })

  it('aggregates company and category breakdowns dynamically sorted by chunk count', () => {
    const docs: DocumentItem[] = [
      makeDoc({ id: '1', title: '[GitLab 官方手册] 远程办公', fileName: 'gitlab-remote.md', category: 'REMOTE', chunkCount: 80 }),
      makeDoc({ id: '2', title: '[GitLab 官方手册] 差旅报销', fileName: 'gitlab-travel.md', category: 'TRAVEL_EXPENSE', chunkCount: 65 }),
      makeDoc({ id: '3', title: '[Google 工程规范] 代码评审', fileName: 'google-cr.md', category: 'ENGINEERING', chunkCount: 95 }),
      makeDoc({ id: '4', title: '差旅报销制度', fileName: '02-travel-reimbursement-policy.md', category: 'TRAVEL', chunkCount: 12 })
    ]

    const summary = summarizeCorpusProvenance(docs)
    expect(summary.totalDocuments).toBe(4)
    expect(summary.totalChunks).toBe(252)
    expect(summary.uniqueCompanies).toBe(3)
    expect(summary.byCompany[0]).toMatchObject({ company: 'GitLab', documentCount: 2, chunkCount: 145 })
    expect(summary.byCompany[1]).toMatchObject({ company: 'Google', documentCount: 1, chunkCount: 95 })
    expect(summary.byCompany[2]).toMatchObject({ company: '星辰智联科技', documentCount: 1, chunkCount: 12 })
    expect(categoryLabel('TRAVEL_EXPENSE')).toBe('差旅与费用报销')
    expect(categoryLabel('ENGINEERING')).toBe('研发规范与代码评审')
  })
})
