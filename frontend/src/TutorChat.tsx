import { useState, type FormEvent, type ReactNode } from 'react'
import { AnswerView } from './AnswerView'
import { TutorError, type Citation, type TutorResponse } from './api'

export type Entry =
  | { id: number; question: string; state: 'loading' }
  | { id: number; question: string; state: 'done'; response: TutorResponse }
  | { id: number; question: string; state: 'error'; message: string }

// New entries count up from 1; entries restored from a saved attempt use negative ids, so they never collide.
let nextId = 1

interface Props {
  ask: (question: string) => Promise<TutorResponse>
  examples?: string[]
  /** Entries to start with (a restored task attempt). */
  initial?: Entry[]
  /** When set, the chat is read-only and this message replaces the form. */
  locked?: string | null
  /** Called after each answer arrives (not after an error). */
  onAnswered?: () => void
  onCitationOpen?: (citation: Citation) => void
  /** Rendered above the history, e.g. the session bar. */
  top?: (entries: Entry[]) => ReactNode
  inputLabel?: string
}

export function TutorChat({
  ask,
  examples = [],
  initial = [],
  locked = null,
  onAnswered,
  onCitationOpen,
  top,
  inputLabel = 'Question',
}: Props) {
  const [question, setQuestion] = useState('')
  const [entries, setEntries] = useState<Entry[]>(initial)
  const loading = entries.some((e) => e.state === 'loading')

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
    if (done.state === 'done') onAnswered?.()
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
    <div className="chat">
      {top?.(entries)}

      <ol className="history" aria-label="Questions and answers" aria-live="polite">
        {entries.map((e) => (
          <li key={e.id} className="entry">
            <p className="question">{e.question}</p>
            {e.state === 'loading' && <Skeleton />}
            {e.state === 'done' && <AnswerView response={e.response} onCitationOpen={onCitationOpen} />}
            {e.state === 'error' && (
              <div className="error" role="alert">
                <span>{e.message}</span>
                {!locked && (
                  <button type="button" disabled={loading} onClick={() => void run(e.question, e.id)}>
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
          <form className="ask" onSubmit={onSubmit}>
            <label htmlFor="question" className="sr-only">
              {inputLabel}
            </label>
            <textarea
              id="question"
              value={question}
              maxLength={1000}
              rows={3}
              placeholder="Ask about a company's filings, e.g. its net sales or risk factors"
              onChange={(e) => setQuestion(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault()
                  submit(question)
                }
              }}
            />
            <button type="submit" disabled={loading || !question.trim()}>
              {loading ? 'Asking…' : 'Ask'}
            </button>
          </form>

          {examples.length > 0 && (
            <div className="examples">
              <span>Try:</span>
              {examples.map((q) => (
                <button key={q} type="button" disabled={loading} onClick={() => submit(q)}>
                  {q}
                </button>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  )
}

function Skeleton() {
  return (
    <div className="skeleton" role="status">
      <span className="sr-only">Looking in the approved sources…</span>
      <span className="sk-line" aria-hidden="true" />
      <span className="sk-line" aria-hidden="true" />
      <span className="sk-line sk-short" aria-hidden="true" />
    </div>
  )
}
