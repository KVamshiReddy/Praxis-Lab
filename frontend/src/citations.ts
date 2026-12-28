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

// A figure in text: 478,834 / $1,234.5 / 17.8 / 1234. Years and small counts are left out by figuresInAnswer.
const NUMBER = /\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?/g

/** "$478,834" and "478834" and "478,834.0" all become "478834". */
export function normalizeNumber(token: string): string {
  return String(Number(token.replace(/[$,]/g, '')))
}

/**
 * The figures an answer states, normalized, ignoring commas, $ and citation numbers.
 * Plain years (1900-2099) and numbers under 100 without a decimal are left out: they match too much of a passage.
 */
export function figuresInAnswer(answer: string): Set<string> {
  const text = parseAnswer(answer)
    .map((s) => (s.kind === 'text' ? s.text : ' '))
    .join('')
  const out = new Set<string>()
  for (const m of text.matchAll(NUMBER)) {
    const raw = m[0]
    const plain = raw.replace(/,/g, '')
    const isYear = /^(19|20)\d{2}$/.test(raw)
    const isSmall = !raw.includes('.') && !raw.includes(',') && Number(plain) < 100
    if (!isYear && !isSmall) out.add(normalizeNumber(raw))
  }
  return out
}

export interface PassageLine {
  /** A table row ("label | column | value") that holds a figure from the answer. */
  row: boolean
  parts: { text: string; mark: boolean }[]
}

/** Splits a passage into lines and marks every number that is one of the figures. */
export function highlightPassage(text: string, figures: Set<string>): PassageLine[] {
  return text.split('\n').map((line) => {
    const parts: PassageLine['parts'] = []
    let last = 0
    let found = false
    if (figures.size > 0) {
      for (const m of line.matchAll(NUMBER)) {
        const start = m.index ?? 0
        if (!figures.has(normalizeNumber(m[0]))) continue
        if (start > last) parts.push({ text: line.slice(last, start), mark: false })
        parts.push({ text: m[0], mark: true })
        last = start + m[0].length
        found = true
      }
    }
    if (last < line.length || parts.length === 0) parts.push({ text: line.slice(last), mark: false })
    return { row: found && line.includes('|'), parts }
  })
}

/** "Apple Inc. · 10-K · FY ended 2026-09-26 · Item 8 Financial Statements" for a source chip. */
export function sourceLabel(c: { contextHeader: string | null; section: string | null; title: string | null }): string {
  const h = parseHeader(c.contextHeader)
  const fields = [h.company, h.form, h.period, h.section ?? c.section ?? undefined].filter(Boolean)
  return fields.length > 0 ? fields.join(' · ') : (c.title ?? 'Source')
}

/** The answer and its numbered sources as plain text, for copying. */
export function answerAsPlainText(answer: string, citations: { n: number; contextHeader: string | null; section: string | null; title: string | null }[]): string {
  if (citations.length === 0) return answer
  const lines = [...citations]
    .sort((a, b) => a.n - b.n)
    .map((c) => {
      const where = c.contextHeader ?? [c.title, c.section].filter(Boolean).join(' | ')
      return `[${c.n}] ${where}${c.title && c.contextHeader ? ` (${c.title})` : ''}`
    })
  return `${answer}\n\nSources:\n${lines.join('\n')}`
}
