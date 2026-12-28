import { describe, expect, it } from 'vitest'
import { parseAnswer, parseHeader } from './citations'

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
