import { describe, expect, it } from 'vitest'
import { figuresInAnswer, highlightPassage, normalizeNumber, parseAnswer, parseHeader, sourceLabel } from './citations'

describe('parseAnswer', () => {
  it('splits text and single citations', () => {
    expect(parseAnswer("Apple's total net sales were $478,834 million [1].")).toEqual([
      { kind: 'text', text: "Apple's total net sales were $478,834 million " },
      { kind: 'cite', n: 1 },
      { kind: 'text', text: '.' },
    ])
  })

  it('gives one chip per number for adjacent, listed and ranged citations', () => {
    const cites = (s: string) => parseAnswer(s).filter((x) => x.kind === 'cite').map((x) => (x.kind === 'cite' ? x.n : 0))
    expect(cites('Risks include competition [1][2].')).toEqual([1, 2])
    expect(cites('See [1, 3; 4].')).toEqual([1, 3, 4])
    expect(cites('See [2-4] and [5–6].')).toEqual([2, 3, 4, 5, 6])
  })

  it('leaves non-citation brackets and plain text alone', () => {
    expect(parseAnswer('No sources here.')).toEqual([{ kind: 'text', text: 'No sources here.' }])
    expect(parseAnswer('a [note] b')).toEqual([{ kind: 'text', text: 'a [note] b' }])
  })
})

describe('parseHeader', () => {
  it('reads company, form, period, section and units', () => {
    expect(
      parseHeader(
        'Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | Note 14 Segment Information | in millions',
      ),
    ).toEqual({
      company: 'Apple Inc.',
      form: '10-K',
      period: 'FY ended 2026-09-26',
      section: 'Item 8 Financial Statements · Note 14 Segment Information',
      units: 'in millions',
    })
  })

  it('handles headers without units and missing headers', () => {
    expect(parseHeader('Apple Inc. | 10-K | FY ended 2026-09-26 | Item 1A Risk Factors')).toEqual({
      company: 'Apple Inc.',
      form: '10-K',
      period: 'FY ended 2026-09-26',
      section: 'Item 1A Risk Factors',
      units: undefined,
    })
    expect(parseHeader(null)).toEqual({})
  })
})

describe('figuresInAnswer', () => {
  it('finds figures ignoring commas, $ and citation numbers, and skips years and small counts', () => {
    expect([...figuresInAnswer('Net sales grew 15.1%: 478,834 - 416,161 = $62,673 million in 2026 [1][12].')]).toEqual([
      '15.1',
      '478834',
      '416161',
      '62673',
    ])
    expect(figuresInAnswer('Apple has 3 segments [1].').size).toBe(0)
    expect(normalizeNumber('$1,234.50')).toBe('1234.5')
  })
})

describe('highlightPassage', () => {
  it('marks matching numbers and flags table rows only', () => {
    const lines = highlightPassage('Total net sales | 2026 | $478,834\nNet sales were 478834 in total.\nOther | 2026 | 1,000', new Set(['478834']))
    expect(lines.map((l) => l.row)).toEqual([true, false, false])
    expect(lines[0].parts).toEqual([
      { text: 'Total net sales | 2026 | $', mark: false },
      { text: '478,834', mark: true },
    ])
    expect(lines[1].parts.filter((p) => p.mark).map((p) => p.text)).toEqual(['478834'])
    expect(lines[2].parts).toEqual([{ text: 'Other | 2026 | 1,000', mark: false }])
  })

  it('keeps empty lines', () => {
    expect(highlightPassage('a\n\nb', new Set()).map((l) => l.parts.map((p) => p.text).join(''))).toEqual(['a', '', 'b'])
  })
})

describe('sourceLabel', () => {
  it('falls back to the section and title', () => {
    expect(sourceLabel({ contextHeader: null, section: 'Item 7', title: 'T' })).toBe('Item 7')
    expect(sourceLabel({ contextHeader: null, section: null, title: 'How to read a 10-K' })).toBe('How to read a 10-K')
  })
})
