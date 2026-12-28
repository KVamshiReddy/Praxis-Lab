import { Fragment, useEffect, useRef, useState } from 'react'
import type { Citation, TutorResponse } from './api'
import { answerAsPlainText, figuresInAnswer, highlightPassage, parseAnswer, parseHeader, sourceLabel } from './citations'

interface Explained {
  /** The reason in plain words. */
  reason: string
  /** One line on what the student can do instead. */
  help: string
}

const NAME_IT = 'Try naming the company and the fiscal year, for example "Apple net sales fiscal 2026".'
const NOT_ADVICE = 'I can explain what filings say, not what to buy or sell.'
const ASK_ABOUT_FILINGS = "Ask about a company's filings instead, for example its net sales or risk factors."
const ASK_AGAIN = 'Try asking again, or rephrase the question.'
const SEPARATELY = 'Try asking for each figure on its own, then compare them.'

const REFUSALS: Record<string, Explained> = {
  INVESTMENT_ADVICE: { reason: 'The question asks for investment advice.', help: NOT_ADVICE },
  PRICE_PREDICTION: {
    reason: 'The question asks for a stock price prediction.',
    help: 'I can explain past results in the filings, not predict prices.',
  },
  MODEL_REFUSED: {
    reason: 'The tutor declined: the question asks for advice, a prediction, or its own instructions.',
    help: NOT_ADVICE,
  },
  PROMPT_ATTACK: { reason: "The question tries to change or reveal the tutor's instructions.", help: ASK_ABOUT_FILINGS },
  PROMPT_LEAK: { reason: "The reply repeated the tutor's instructions, so it was withheld.", help: ASK_ABOUT_FILINGS },
  ADVICE_IN_ANSWER: { reason: 'The reply contained investment advice, so it was withheld.', help: NOT_ADVICE },
  COST_CAP_REACHED: {
    reason: "You've reached your cost cap.",
    help: 'Ask the course admin to raise your cap. Nothing more is charged until then.',
  },
}

const ABSTENTIONS: Record<string, Explained> = {
  NOTHING_RETRIEVED: { reason: 'No passage in the approved sources matched the question.', help: NAME_IT },
  NOT_IN_BASE: { reason: "The passages found don't contain the answer.", help: NAME_IT },
  NO_CITATIONS: { reason: "The tutor's reply did not cite a source, so it was withheld.", help: ASK_AGAIN },
  UNKNOWN_CITATION: { reason: "The tutor's reply cited a passage it was not given, so it was withheld.", help: ASK_AGAIN },
  EMPTY: { reason: 'The tutor returned an empty reply.', help: ASK_AGAIN },
  NO_CALCULATION: { reason: "The tutor didn't show its calculation, so the answer was withheld.", help: SEPARATELY },
  INPUT_NOT_IN_PASSAGES: {
    reason: 'The calculation used a number that is not in the cited sources, so the answer was withheld.',
    help: SEPARATELY,
  },
  WRONG_ARITHMETIC: { reason: 'The calculation was wrong, so the answer was withheld.', help: SEPARATELY },
}

const OTHER_REFUSAL: Explained = { reason: 'The tutor declined this question.', help: NOT_ADVICE }
const OTHER_ABSTENTION: Explained = { reason: "The approved sources don't answer this question.", help: NAME_IT }

const BADGES = {
  ANSWERED: 'Answered',
  ABSTAINED: 'Not in the approved base',
  REFUSED: 'Refused',
} as const

export function AnswerView({
  response,
  onCitationOpen,
}: {
  response: TutorResponse
  /** Called when the student opens a cited passage (not when closing it). */
  onCitationOpen?: (citation: Citation) => void
}) {
  const status = response.status
  return (
    <div className={`answer answer-${status.toLowerCase()}`}>
      <span className={`badge badge-${status.toLowerCase()}`}>{BADGES[status]}</span>
      {status === 'ANSWERED' && <Answered response={response} onCitationOpen={onCitationOpen} />}
      {status === 'ABSTAINED' && (
        <Explanation explained={(response.reason && ABSTENTIONS[response.reason]) || OTHER_ABSTENTION} />
      )}
      {status === 'REFUSED' && (
        <Explanation
          explained={(response.reason && REFUSALS[response.reason]) || OTHER_REFUSAL}
          message={response.answer}
        />
      )}
      <UsageLine response={response} />
    </div>
  )
}

function Explanation({ explained, message }: { explained: Explained; message?: string }) {
  return (
    <div className="explanation">
      <p className="answer-title">{explained.reason}</p>
      {message && message !== explained.reason && <p className="answer-note">{message}</p>}
      <p className="answer-help">{explained.help}</p>
    </div>
  )
}

function Answered({
  response,
  onCitationOpen,
}: {
  response: TutorResponse
  onCitationOpen?: (citation: Citation) => void
}) {
  const [open, setOpen] = useState<number | null>(null)
  const byN = new Map(response.citations.map((c) => [c.n, c]))
  const shown = open === null ? undefined : byN.get(open)
  const toggle = (n: number) => {
    if (open === n) {
      setOpen(null)
      return
    }
    setOpen(n)
    const c = byN.get(n)
    if (c && onCitationOpen) onCitationOpen(c)
  }
  return (
    <>
      <p className="answer-text">
        {parseAnswer(response.answer).map((seg, i) =>
          seg.kind === 'text' ? (
            <span key={i}>{seg.text}</span>
          ) : byN.has(seg.n) ? (
            <button
              key={i}
              type="button"
              className={`chip${open === seg.n ? ' chip-open' : ''}`}
              aria-expanded={open === seg.n}
              aria-label={`Source ${seg.n}`}
              onClick={() => toggle(seg.n)}
            >
              {seg.n}
            </button>
          ) : (
            <span key={i}>[{seg.n}]</span>
          ),
        )}
      </p>
      {shown && <Passage citation={shown} answer={response.answer} />}
      {response.citations.length > 0 && (
        <ul className="sources" aria-label="Sources">
          {[...response.citations]
            .sort((a, b) => a.n - b.n)
            .map((c) => (
              <li key={c.n}>
                <button
                  type="button"
                  className={`source-chip${open === c.n ? ' source-chip-open' : ''}`}
                  aria-pressed={open === c.n}
                  aria-label={`Open source ${c.n}: ${sourceLabel(c)}`}
                  title={c.title ?? undefined}
                  onClick={() => toggle(c.n)}
                >
                  <span className="source-n">{c.n}</span>
                  {sourceLabel(c)}
                </button>
              </li>
            ))}
        </ul>
      )}
      <CopyButton text={answerAsPlainText(response.answer, response.citations)} />
    </>
  )
}

function Passage({ citation, answer }: { citation: Citation; answer: string }) {
  const h = parseHeader(citation.contextHeader)
  const box = useRef<HTMLQuoteElement>(null)
  const lines = highlightPassage(citation.text || citation.snippet, figuresInAnswer(answer))

  // Scroll the passage box (not the page) to the first highlighted figure.
  useEffect(() => {
    const el = box.current
    const mark = el?.querySelector('mark')
    if (el && mark) el.scrollTop = Math.max(0, mark.offsetTop - 24)
  }, [citation.n])

  return (
    <section className="passage" aria-label={`Passage ${citation.n}`}>
      <dl>
        {h.company && <Field label="Company" value={h.company} />}
        {h.form && <Field label="Form" value={h.form} />}
        {h.period && <Field label="Period" value={h.period} />}
        <Field label="Section" value={h.section ?? citation.section ?? '—'} />
        {h.units && <Field label="Units" value={h.units} />}
      </dl>
      {citation.title && <p className="passage-title">{citation.title}</p>}
      <blockquote ref={box} className="passage-text" tabIndex={0} aria-label={`Passage ${citation.n} text`}>
        {lines.map((line, i) => (
          <Fragment key={i}>
            {i > 0 && '\n'}
            <span className={line.row ? 'hl-row' : undefined}>
              {line.parts.map((p, j) => (p.mark ? <mark key={j}>{p.text}</mark> : <Fragment key={j}>{p.text}</Fragment>))}
            </span>
          </Fragment>
        ))}
      </blockquote>
    </section>
  )
}

function CopyButton({ text }: { text: string }) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle')
  useEffect(() => {
    if (state === 'idle') return
    const t = setTimeout(() => setState('idle'), 2000)
    return () => clearTimeout(t)
  }, [state])

  async function copy() {
    try {
      await navigator.clipboard.writeText(text)
      setState('copied')
    } catch {
      setState('failed')
    }
  }

  return (
    <button type="button" className="copy" onClick={() => void copy()}>
      {state === 'copied' ? 'Copied' : state === 'failed' ? "Couldn't copy" : 'Copy answer'}
    </button>
  )
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </>
  )
}

function UsageLine({ response }: { response: TutorResponse }) {
  const { inputTokens, outputTokens, costUsd } = response.usage
  return (
    <p className="usage">
      {inputTokens.toLocaleString('en-US')} input + {outputTokens.toLocaleString('en-US')} output tokens · $
      {Number(costUsd).toFixed(6)}
    </p>
  )
}
