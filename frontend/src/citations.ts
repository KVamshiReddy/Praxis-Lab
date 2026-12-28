export type Segment = { kind: 'text'; text: string } | { kind: 'cite'; n: number }

// Same forms the backend's ReplyValidator accepts: [1], [1, 2], [1; 2], [1-3], [1–3].
const CITATION = /\[(\s*\d{1,3}(?:\s*(?:,|;|-|–)\s*\d{1,3})*\s*)\]/g

/** Splits an answer into text and citation numbers; "[1][2]" gives two chips, "[2-3]" gives 2 and 3. */
export function parseAnswer(answer: string): Segment[] {
  const out: Segment[] = []
  let last = 0
  for (const m of answer.matchAll(CITATION)) {
    const start = m.index ?? 0
    if (start > last) out.push({ kind: 'text', text: answer.slice(last, start) })
    for (const n of expand(m[1])) out.push({ kind: 'cite', n })
    last = start + m[0].length
  }
  if (last < answer.length) out.push({ kind: 'text', text: answer.slice(last) })
  return out
}

function expand(inner: string): number[] {
  const nums: number[] = []
  for (const part of inner.split(/[,;]/)) {
    const range = part.match(/(\d{1,3})\s*[-–]\s*(\d{1,3})/)
    if (range) {
      const [a, b] = [Number(range[1]), Number(range[2])]
      for (let i = Math.min(a, b); i <= Math.max(a, b); i++) nums.push(i)
    } else if (part.trim()) {
      nums.push(Number(part.trim()))
    }
  }
  return nums
}

export interface HeaderParts {
  company?: string
  form?: string
  period?: string
  section?: string
  units?: string
}

/**
 * Reads a context header such as
 * "Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | Note 14 Segment Information | in millions".
 */
export function parseHeader(header: string | null | undefined): HeaderParts {
  if (!header) return {}
  const parts = header.split(' | ').map((p) => p.trim()).filter(Boolean)
  const units = parts.length > 1 && /^in (millions|billions|thousands)/i.test(parts[parts.length - 1])
    ? parts.pop()
    : undefined
  const [company, form, period, ...rest] = parts
  return { company, form, period, section: rest.length ? rest.join(' · ') : undefined, units }
}
