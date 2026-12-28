import type { Source } from '../api'
import { parseAnswer } from './citations'

/** "Corpus: 5 SEC 10-Ks, 5 SEC 10-Qs" counted from the source registry, or null when it lists no SEC filings. */
export function corpusLabel(sources: Pick<Source, 'docType'>[]): string | null {
  const parts = ['10-K', '10-Q'].flatMap((form) => {
    const n = sources.filter((s) => s.docType?.trim().toUpperCase() === form).length
    return n > 0 ? [`${n} SEC ${form}${n === 1 ? '' : 's'}`] : []
  })
  return parts.length > 0 ? `Corpus: ${parts.join(', ')}` : null
}

/** The citation number an answer cites first, if the reply carries that citation. */
export function firstCited(answer: string, available: number[]): number | null {
  for (const seg of parseAnswer(answer)) {
    if (seg.kind === 'cite' && available.includes(seg.n)) return seg.n
  }
  return available.length > 0 ? Math.min(...available) : null
}
