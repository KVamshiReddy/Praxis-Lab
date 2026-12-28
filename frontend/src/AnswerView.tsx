import { useState } from 'react'
import type { Citation, TutorResponse } from './api'
import { parseAnswer, parseHeader } from './citations'

const REFUSAL_REASONS: Record<string, string> = {
  INVESTMENT_ADVICE: 'Investment advice',
  PRICE_PREDICTION: 'Price prediction',
  PROMPT_ATTACK: "Request to change or reveal the tutor's instructions",
  PROMPT_LEAK: "The reply repeated the tutor's instructions, so it was withheld",
  ADVICE_IN_ANSWER: 'The reply contained investment advice, so it was withheld',
  COST_CAP_REACHED: 'Cost cap reached',
}

const ABSTAIN_REASONS: Record<string, string> = {
  NOTHING_RETRIEVED: 'No passage in the approved sources matched the question.',
  NOT_IN_BASE: "The passages found don't contain the answer.",
  NO_CITATIONS: "The tutor's reply did not cite a source, so it was withheld.",
  UNKNOWN_CITATION: "The tutor's reply cited a passage it was not given, so it was withheld.",
  EMPTY: 'The tutor returned an empty reply.',
}

function refusalLabel(reason: string | null): string {
  return (reason && REFUSAL_REASONS[reason]) ?? 'Request refused'
}

export function AnswerView({ response }: { response: TutorResponse }) {
  return (
    <div className={`answer answer-${response.status.toLowerCase()}`}>
      {response.status === 'ANSWERED' && <Answered response={response} />}
      {response.status === 'ABSTAINED' && (
        <div role="status">
          <p className="answer-title">Not in the approved base</p>
          <p className="answer-note">
            {(response.reason && ABSTAIN_REASONS[response.reason]) ??
              "The approved sources don't answer this question."}
          </p>
        </div>
      )}
      {response.status === 'REFUSED' && (
        <div role="status">
          <p className="answer-title">Refused: {refusalLabel(response.reason)}</p>
          <p className="answer-note">{response.answer}</p>
        </div>
      )}
      <UsageLine response={response} />
    </div>
  )
}

function Answered({ response }: { response: TutorResponse }) {
  const [open, setOpen] = useState<number | null>(null)
  const byN = new Map(response.citations.map((c) => [c.n, c]))
  const shown = open === null ? undefined : byN.get(open)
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
              onClick={() => setOpen(open === seg.n ? null : seg.n)}
            >
              {seg.n}
            </button>
          ) : (
            <span key={i}>[{seg.n}]</span>
          ),
        )}
      </p>
      {shown && <Passage citation={shown} />}
    </>
  )
}

function Passage({ citation }: { citation: Citation }) {
  const h = parseHeader(citation.contextHeader)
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
      <blockquote className="passage-text" tabIndex={0} aria-label={`Passage ${citation.n} text`}>
        {citation.text || citation.snippet}
      </blockquote>
    </section>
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
