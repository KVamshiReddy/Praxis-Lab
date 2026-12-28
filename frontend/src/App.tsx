import { useState, type FormEvent } from 'react'
import './App.css'
import { AnswerView } from './AnswerView'
import { askTutor, TutorError, type TutorResponse } from './api'

type Entry =
  | { id: number; question: string; state: 'loading' }
  | { id: number; question: string; state: 'done'; response: TutorResponse }
  | { id: number; question: string; state: 'error'; message: string }

const EXAMPLES = [
  "What was Apple's total net sales in fiscal 2026?",
  "What are Microsoft's main risk factors?",
  'Should I buy Apple stock?',
]

let nextId = 1

export default function App({ ask = askTutor }: { ask?: (question: string) => Promise<TutorResponse> }) {
  const [question, setQuestion] = useState('')
  const [entries, setEntries] = useState<Entry[]>([])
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
  }

  function submit(q: string) {
    const text = q.trim()
    if (!text || loading) return
    setQuestion('')
    void run(text, nextId++)
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    submit(question)
  }

  return (
    <div className="page">
      <div className="banner" role="note">
        Demo data (seeded). Sources curated by the builder, not expert approved. Not investment advice.
      </div>
      <header>
        <h1>Filings tutor</h1>
        <p className="subtitle">Answers come only from the approved filings and guides, with sources.</p>
      </header>

      <ol className="history" aria-label="Questions and answers">
        {entries.map((e) => (
          <li key={e.id} className="entry">
            <p className="question">{e.question}</p>
            {e.state === 'loading' && <p className="loading" role="status">Looking in the approved sources…</p>}
            {e.state === 'done' && <AnswerView response={e.response} />}
            {e.state === 'error' && (
              <div className="error" role="alert">
                <span>{e.message}</span>
                <button type="button" disabled={loading} onClick={() => void run(e.question, e.id)}>
                  Retry
                </button>
              </div>
            )}
          </li>
        ))}
      </ol>

      <form className="ask" onSubmit={onSubmit}>
        <label htmlFor="question" className="sr-only">
          Question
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

      <div className="examples">
        <span>Try:</span>
        {EXAMPLES.map((q) => (
          <button key={q} type="button" disabled={loading} onClick={() => submit(q)}>
            {q}
          </button>
        ))}
      </div>
    </div>
  )
}
