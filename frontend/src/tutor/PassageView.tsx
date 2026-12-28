import { Fragment, useEffect, useRef } from 'react'
import type { Citation } from '../api'
import { figuresInAnswer, highlightPassage, parseHeader, type PassageLine } from './citations'

/**
 * The full text of a cited passage, with the figures from the answer highlighted.
 * The text box (not the page) scrolls to the first highlighted figure.
 */
export function PassageView({ citation, answer }: { citation: Citation; answer: string }) {
  const h = parseHeader(citation.contextHeader)
  const box = useRef<HTMLQuoteElement>(null)
  const lines = highlightPassage(citation.text || citation.snippet, figuresInAnswer(answer))

  // Some line holds a cited figure: the other lines are muted, so the cited one stands out.
  const anyCited = lines.some((line) => line.parts.some((p) => p.mark))

  // Scroll the box (not the page) so the first highlighted figure sits in its vertical middle.
  useEffect(() => {
    const el = box.current
    const mark = el?.querySelector('mark')
    if (el && mark) el.scrollTop = Math.max(0, mark.offsetTop - (el.clientHeight - mark.offsetHeight) / 2)
  }, [citation.n])

  return (
    <section className="passage" aria-label={`Passage ${citation.n}`}>
      <dl>
        {h.company && <Field label="Company" value={h.company} />}
        {h.form && <Field label="Form" value={h.form} />}
        {h.period && <Field label="Period" value={h.period} />}
        <Field label="Section" value={h.section ?? citation.section ?? 'Not given'} />
        {h.units && <Field label="Units" value={h.units} />}
      </dl>
      {citation.title && <p className="passage-title">{citation.title}</p>}
      <blockquote
        ref={box}
        className={`passage-text${anyCited ? ' has-cited' : ''}`}
        tabIndex={0}
        aria-label={`Passage ${citation.n} text`}
      >
        {lines.map((line, i) => (
          <Fragment key={i}>
            {i > 0 && '\n'}
            <span className={lineClass(line)}>
              {line.parts.map((p, j) => (p.mark ? <mark key={j}>{p.text}</mark> : <Fragment key={j}>{p.text}</Fragment>))}
            </span>
          </Fragment>
        ))}
      </blockquote>
    </section>
  )
}

function lineClass(line: PassageLine): string | undefined {
  const cited = line.parts.some((p) => p.mark)
  const names = [line.row && 'hl-row', cited && 'cited-line'].filter(Boolean)
  return names.length > 0 ? names.join(' ') : undefined
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </>
  )
}
