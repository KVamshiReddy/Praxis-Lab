import { describe, expect, it } from 'vitest'
import { corpusLabel, firstCited } from './corpus'

describe('corpusLabel', () => {
  it('counts SEC 10-Ks and 10-Qs from the registry', () => {
    const forms = ['10-K', '10-K', '10-K', '10-K', '10-K', '10-Q', '10-Q', 'guide']
    expect(corpusLabel(forms.map((docType) => ({ docType })))).toBe('Corpus: 5 SEC 10-Ks, 2 SEC 10-Qs')
    expect(corpusLabel([{ docType: '10-k' }])).toBe('Corpus: 1 SEC 10-K')
  })

  it('is null when there are no SEC filings, so the chip is left out', () => {
    expect(corpusLabel([])).toBeNull()
    expect(corpusLabel([{ docType: 'guide' }])).toBeNull()
  })
})

describe('firstCited', () => {
  it('is the first citation in the answer that the reply carries', () => {
    expect(firstCited('A [3]. B [1].', [1, 3])).toBe(3)
    expect(firstCited('A [9]. B [2].', [1, 2])).toBe(2)
  })

  it('falls back to the lowest citation, or null with none', () => {
    expect(firstCited('No markers.', [4, 2])).toBe(2)
    expect(firstCited('No markers.', [])).toBeNull()
  })
})
