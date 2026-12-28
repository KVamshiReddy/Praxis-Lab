import { useEffect, useState } from 'react'
import type { Citation, TutorResponse } from '../api'
import { StatusBadge } from '../components/StatusBadge'
import { answerAsPlainText, parseAnswer, sourceLabel } from './citations'
import { PassageView } from './PassageView'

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
  ABSTAINED: 'Not answered',
  REFUSED: 'Refused',
} as const

/**
 * Shows cited passages in a separate panel instead of under the answer.
 * open is the citation number shown there for this answer, or null.
 */
export interface PassagePanelControl {
  open: number | null
  onToggle: (citation: Citation | null) => void
}

export function AnswerView({
  response,
  onCitationOpen,
  panel,
}: {
  response: TutorResponse
  /** Called when the student opens a cited passage (not when closing it). */
  onCitationOpen?: (citation: Citation) => void
  /** Without it, an opened passage shows under the answer. */
  panel?: PassagePanelControl
}) {
  const status = response.status
  return (
    <div className={`answer answer-${status.toLowerCase()}`}>
      <StatusBadge kind={status.toLowerCase()}>{BADGES[status]}</StatusBadge>
      {status === 'ANSWERED' && <Answered response={response} onCitationOpen={onCitationOpen} panel={panel} />}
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
  panel,
}: {
  response: TutorResponse
  onCitationOpen?: (citation: Citation) => void
  panel?: PassagePanelControl
}) {
  const [inlineOpen, setInlineOpen] = useState<number | null>(null)
  const open = panel ? panel.open : inlineOpen
  const byN = new Map(response.citations.map((c) => [c.n, c]))
  const shown = panel || open === null ? undefined : byN.get(open)
  const toggle = (n: number) => {
    const c = byN.get(n)
    if (open === n || !c) {
      if (panel) panel.onToggle(null)
      else setInlineOpen(null)
      return
    }
    if (panel) panel.onToggle(c)
    else setInlineOpen(n)
    onCitationOpen?.(c)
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
      {shown && <PassageView citation={shown} answer={response.answer} />}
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


function UsageLine({ response }: { response: TutorResponse }) {
  const { inputTokens, outputTokens, costUsd } = response.usage
  return (
    <p className="usage">
      {inputTokens.toLocaleString('en-US')} input + {outputTokens.toLocaleString('en-US')} output tokens · $
      {Number(costUsd).toFixed(6)}
    </p>
  )
}
