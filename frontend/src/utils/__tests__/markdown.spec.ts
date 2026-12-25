import { describe, expect, it } from 'vitest'
import { extractCitationIndices, renderMarkdownWithCitations } from '@/utils/markdown'

describe('markdown & citation rendering', () => {
  it('transforms inline [1] and [2] citations into clickable buttons', () => {
    const html = renderMarkdownWithCitations(
      '一线城市酒店上限为 **650元/晚** [1]，餐补标准为 120元/天 [2]。'
    )
    expect(html).toContain('<strong>650元/晚</strong>')
    expect(html).toContain('data-citation-index="1"')
    expect(html).toContain('data-citation-index="2"')
    expect(html).toContain('eka-citation-chip')
  })

  it('does NOT corrupt array indices like items[1] inside code blocks or inline code', () => {
    const md = 'Inline `arr[1]` and fenced:\n```ts\nconst x = list[2]\n```\nCited [3].'
    const html = renderMarkdownWithCitations(md)
    expect(html).not.toContain('data-citation-index="1"')
    expect(html).not.toContain('data-citation-index="2"')
    expect(html).toContain('data-citation-index="3"')
    expect(html).toContain('class="language-ts"')
  })

  it('escapes raw HTML to prevent XSS injection', () => {
    const html = renderMarkdownWithCitations('<script>alert("xss")</script> 安全文本 [1]')
    expect(html).not.toContain('<script>')
    expect(html).toContain('&lt;script&gt;')
  })

  it('extracts sorted unique citation indices', () => {
    expect(extractCitationIndices('参见 [2]、[1] 和 [2] 以及 [4]')).toEqual([1, 2, 4])
  })
})
