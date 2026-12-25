import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import CitationTracePanel from '@/components/CitationTracePanel.vue'
import ApprovalCard from '@/components/ApprovalCard.vue'
import type { ApprovalRequest } from '@/types/api'

describe('UI Components', () => {
  it('MarkdownRenderer emits citation-click when inline chip is clicked', async () => {
    const wrapper = mount(MarkdownRenderer, {
      props: {
        content: '根据差旅政策 [1]，一线城市报销上限为 650 元 [2]。'
      }
    })

    const chips = wrapper.findAll('[data-citation-index]')
    expect(chips).toHaveLength(2)
    await chips[1].trigger('click')

    expect(wrapper.emitted('citation-click')).toEqual([[2]])
  })

  it('CitationTracePanel displays citations and switches to Agent Trace tab', async () => {
    const wrapper = mount(CitationTracePanel, {
      props: {
        tab: 'citations',
        citations: [
          {
            index: 1,
            documentTitle: '差旅管理与报销制度',
            fileName: '02-travel-reimbursement-policy.md',
            pageNumber: 1,
            sectionTitle: '2.2 酒店住宿费上限',
            snippet: '一线城市（北上广深）650元/晚',
            score: 0.91,
            accessLevel: 'ALL_EMPLOYEES'
          }
        ],
        steps: [
          {
            id: 's1',
            stepOrder: 1,
            fromState: 'CREATED',
            toState: 'PLANNING',
            stepName: 'plan_execution',
            latencyMs: 12
          }
        ],
        selectedCitationIndex: 1,
        runMeta: {
          runId: 'run-abcdef12',
          latencyMs: 180,
          totalTokens: 420,
          estimatedCostUsd: 0.0002,
          state: 'COMPLETED'
        }
      }
    })

    expect(wrapper.findAll('[data-testid="citation-item"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('差旅管理与报销制度')
    expect(wrapper.text()).toContain('0.910')

    await wrapper.setProps({ tab: 'trace' })
    expect(wrapper.text()).toContain('CREATED → PLANNING')
    expect(wrapper.text()).toContain('420')
  })

  it('ApprovalCard enforces ADMIN-only approval controls and emits decision', async () => {
    const approval: ApprovalRequest = {
      id: 'apr-99',
      runId: 'run-99',
      toolName: 'publish_policy_notice',
      actionSummary: '向全员发布新差旅标准',
      argumentsJson: '{"title":"差旅标准更新","audience":"ALL_EMPLOYEES"}',
      status: 'PENDING',
      createdAt: '2026-01-01T00:00:00Z'
    }

    // MEMBER cannot approve
    const memberView = mount(ApprovalCard, {
      props: { approval, canApprove: false }
    })
    expect(memberView.find('[data-testid="approve-btn"]').exists()).toBe(false)
    expect(memberView.text()).toContain('ADMIN')

    // ADMIN can approve with comment
    const adminView = mount(ApprovalCard, {
      props: { approval, canApprove: true }
    })
    await adminView.find('input').setValue('合规，批准发布')
    await adminView.find('[data-testid="approve-btn"]').trigger('click')

    expect(adminView.emitted('decide')).toEqual([
      [
        {
          approvalId: 'apr-99',
          runId: 'run-99',
          approved: true,
          comment: '合规，批准发布'
        }
      ]
    ])
  })
})
