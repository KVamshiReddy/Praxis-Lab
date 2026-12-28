import { useId, useState, type FormEvent, type ReactNode } from 'react'
import { TutorError, type Citation, type TutorResponse } from '../api'
import { AnswerView } from './AnswerView'
import './Tutor.css'

export type Entry =
  | { id: number; question: string; state: 'loading' }
  | { id: number; question: string; state: 'done'; response: TutorResponse }
  | { id: number; question: string; state: 'error'; message: string }

/** Which entry's citation is shown in a separate passage panel. */
export interface OpenCitation {
  entryId: number
  n: number
}

// New entries count up from 1; entries restored from a saved attempt use negative ids, so they never collide.
let nextId = 1

interface Props {
  ask: (question: string) => Promise<TutorResponse>
  examples?: string[]
  /** Entries to start with (a restored task attempt). */
  initial?: Entry[]
  /** Text to start the question box with (for example a starter question from the home page). */
  initialQuestion?: string
  /** When set, the chat is read-only and this message replaces the form. */
  locked?: string | null
  /** Called after each answer arrives (not after an error). */
  onAnswered?: (entry: Extract<Entry, { state: 'done' }>) => void
  onCitationOpen?: (citation: Citation) => void
  /** Rendered above the history, e.g. the session cost card. */
  top?: (entries: Entry[]) => ReactNode
  inputLabel?: string
  /** Show passages in a separate panel: the open citation, and a callback when one is opened or closed. */
  passagePanel?: {
    open: OpenCitation | null
    onToggle: (entryId: number, citation: Citation | null, answer: string) => void
  }
  /** A smaller layout for side panels. */
  compact?: boolean
}

export function TutorChat({
  ask,
  examples = [],
  initial = [],
  initialQuestion = '',
  locked = null,
  onAnswered,
  onCitationOpen,
  top,
  inputLabel = 'Question',
  passagePanel,
  compact = false,
}: Props) {
  const [question, setQuestion] = useState(initialQuestion)
  const [entries, setEntries] = useState<Entry[]>(initial)
  const loading = entries.some((e) => e.state === 'loading')
  const inputId = useId()
  const hintId = useId()

  async function run(q: string, id: number) {
    setEntries((list) => {
      const pending: Entry = { id, question: q, state: 'loading' }
      return list.some((e) => e.id === id) ? list.map((e) => (e.id === id ? pending : e)) : [...list, pending]
    })
    let done: Entry
    try {
      done = { id, question: q, state: 'done', response: await ask(q) }
    } catch (e) {
      const message = e instanceof TutorError ? e.message : 'Something went wrong. Try again.'
      done = { id, question: q, state: 'error', message }
    }
    setEntries((list) => list.map((e) => (e.id === id ? done : e)))
    if (done.state === 'done') onAnswered?.(done)
  }

  function submit(q: string) {
    const text = q.trim()
    if (!text || loading || locked) return
    setQuestion('')
    void run(text, nextId++)
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    submit(question)
  }

  return (
    <div className={`chat${compact ? ' chat-compact' : ''}`}>
      {top?.(entries)}

      <ol className="history" aria-label="Questions and answers" aria-live="polite">
        {entries.map((e) => (
          <li key={e.id} className="entry">
            <p className="question">
              <span className="sr-only">Question: </span>
              {e.question}
            </p>
            {e.state === 'loading' && <Looking />}
            {e.state === 'done' && (
              <AnswerView
                response={e.response}
                onCitationOpen={onCitationOpen}
                panel={
                  passagePanel && {
                    open: passagePanel.open?.entryId === e.id ? passagePanel.open.n : null,
                    onToggle: (c) => passagePanel.onToggle(e.id, c, e.response.answer),
                  }
                }
              />
            )}
            {e.state === 'error' && (
              <div className="error" role="alert">
                <span>{e.message}</span>
                {!locked && (
                  <button
                    type="button"
                    className="btn btn-small"
                    disabled={loading}
                    onClick={() => void run(e.question, e.id)}
                  >
                    Retry
                  </button>
                )}
              </div>
            )}
          </li>
        ))}
      </ol>

      {locked ? (
        <p className="locked">{locked}</p>
      ) : (
        <>
          {examples.length > 0 && (
            <div className="examples">
              <span className="label">Try</span>
              {examples.map((q) => (
                <button key={q} type="button" className="example" disabled={loading} onClick={() => submit(q)}>
                  {q}
                </button>
              ))}
            </div>
          )}

          <form className="ask" onSubmit={onSubmit}>
            <label htmlFor={inputId} className="sr-only">
              {inputLabel}
            </label>
            <textarea
              id={inputId}
              value={question}
              maxLength={1000}
              rows={compact ? 2 : 3}
              aria-describedby={hintId}
              placeholder="Ask about a company's filings, for example its net sales or risk factors"
              onChange={(e) => setQuestion(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault()
                  submit(question)
                }
              }}
            />
            <div className="ask-foot">
              <p id={hintId} className="ask-hint">
                Answers require a direct filing citation. No buy, sell or hold advice.
              </p>
              <button type="submit" className="btn btn-primary btn-small" disabled={loading || !question.trim()}>
                {loading ? 'Sending…' : 'Send'}
              </button>
            </div>
          </form>
        </>
      )}
    </div>
  )
}

function Looking() {
  return (
    <div className="looking" role="status">
      <p className="looking-text">Looking in the sources...</p>
      <span className="progress-line" aria-hidden="true" />
      <span className="sk-line" aria-hidden="true" />
      <span className="sk-line sk-short" aria-hidden="true" />
    </div>
  )
}
