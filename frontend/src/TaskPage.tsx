import { useEffect, useRef, useState } from 'react'
import {
  ApiError,
  type Attempt,
  type AttemptSummary,
  type CheckRow,
  type CheckStatus,
  type Reflections,
  type TaskApi,
  type TaskDetail,
} from './api'
import { Banner } from './Banner'
import { TutorChat, type Entry } from './TutorChat'

const AUTOSAVE_MS = 800
const REFLECTION_MAX = 1500

const STORAGE_PREFIX = 'praxis.taskAttempt.'

const STATUSES: { value: CheckStatus; label: string }[] = [
  { value: 'NOT_VERIFIED', label: 'Not verified' },
  { value: 'VERIFIED', label: 'Verified' },
  { value: 'MISTAKE_FOUND', label: 'Mistake found' },
]

const REFLECTIONS: { key: keyof Reflections; label: string }[] = [
  { key: 'aiHelped', label: 'Where did the AI help, and where did it fall short?' },
  { key: 'checked', label: 'What did you check against the filing, and what did you find?' },
  { key: 'nextTime', label: 'What would you do differently next time?' },
]

interface Row extends CheckRow {
  key: number
}

let nextRowKey = 1

type SaveState = 'idle' | 'saving' | 'saved' | { error: string }

interface Loaded {
  task: TaskDetail
  attempt: Attempt
}

/** Finds the attempt saved for this task in this browser, or starts a new one. */
async function loadAttempt(api: TaskApi, taskId: string, fresh: boolean): Promise<Attempt> {
  const stored = fresh ? null : window.localStorage.getItem(STORAGE_PREFIX + taskId)
  if (stored) {
    try {
      return await api.getAttempt(Number(stored))
    } catch (e) {
      if (!(e instanceof ApiError && e.status === 404)) throw e
    }
  }
  const attempt = await api.startAttempt(taskId)
  window.localStorage.setItem(STORAGE_PREFIX + taskId, String(attempt.id))
  return attempt
}

export function TaskPage({ taskId, api }: { taskId: string; api: TaskApi }) {
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reload, setReload] = useState<{ n: number; fresh: boolean }>({ n: 0, fresh: false })

  useEffect(() => {
    let live = true
    Promise.all([api.getTask(taskId), loadAttempt(api, taskId, reload.fresh)]).then(
      ([task, attempt]) => {
        if (!live) return
        setLoaded({ task, attempt })
        setError(null)
      },
      (e: Error) => live && setError(e.message),
    )
    return () => {
      live = false
    }
  }, [api, taskId, reload])

  return (
    <main className="page page-wide" id="task">
      <Banner />
      <p className="crumb">
        <a href="#tasks">← All tasks</a>
      </p>
      {error && (
        <div className="error" role="alert">
          <span>{error}</span>
          <button type="button" onClick={() => setReload((r) => ({ n: r.n + 1, fresh: false }))}>
            Retry
          </button>
        </div>
      )}
      {!loaded && !error && <p className="cap-muted">Loading task…</p>}
      {loaded && (
        <AttemptView
          key={loaded.attempt.id}
          task={loaded.task}
          attempt={loaded.attempt}
          api={api}
          onNewAttempt={() => setReload((r) => ({ n: r.n + 1, fresh: true }))}
        />
      )}
    </main>
  )
}

function AttemptView({
  task,
  attempt,
  api,
  onNewAttempt,
}: {
  task: TaskDetail
  attempt: Attempt
  api: TaskApi
  onNewAttempt: () => void
}) {
  const [answer, setAnswer] = useState(attempt.answer)
  const [rows, setRows] = useState<Row[]>(() => attempt.checks.map((c) => ({ ...c, key: nextRowKey++ })))
  const [reflections, setReflections] = useState<Reflections>(attempt.reflections)
  const [save, setSave] = useState<SaveState>('idle')
  const [summary, setSummary] = useState<AttemptSummary | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const submitted = summary !== null || attempt.status === 'SUBMITTED'

  // Autosave: after a pause in typing, save the whole worksheet. dirty skips the first render.
  const dirty = useRef(false)
  const pending = useRef<Promise<unknown> | null>(null)
  const body = () => ({
    answer,
    reflections,
    checks: rows.map(({ checkId, label, value, status, note }) => ({ checkId, label, value, status, note })),
  })
  const latest = useRef(body)
  useEffect(() => {
    latest.current = body
  })

  useEffect(() => {
    if (!dirty.current || submitted) return
    const t = setTimeout(() => {
      setSave('saving')
      const p = api.saveAttempt(attempt.id, latest.current()).then(
        () => setSave('saved'),
        (e: Error) => setSave({ error: e.message }),
      )
      pending.current = p
    }, AUTOSAVE_MS)
    return () => clearTimeout(t)
  }, [answer, rows, reflections, api, attempt.id, submitted])

  function edit<T>(setter: (v: T) => void) {
    return (v: T) => {
      dirty.current = true
      setter(v)
    }
  }
  const setAnswerDirty = edit(setAnswer)
  const setRowsDirty = edit(setRows)
  const setReflectionsDirty = edit(setReflections)

  async function submit() {
    setSubmitting(true)
    setSubmitError(null)
    try {
      // Save what is on screen first, so nothing typed in the last moment is lost.
      await pending.current
      await api.saveAttempt(attempt.id, latest.current())
      setSave('saved')
      setSummary(await api.submitAttempt(attempt.id))
    } catch (e) {
      setSubmitError(e instanceof Error ? e.message : 'Could not submit. Try again.')
    } finally {
      setSubmitting(false)
    }
  }

  useEffect(() => {
    // A reopened submitted attempt: fetch its summary (submitting again is safe and returns the same summary).
    if (attempt.status === 'SUBMITTED') {
      api.submitAttempt(attempt.id).then(setSummary, () => undefined)
    }
  }, [api, attempt.id, attempt.status])

  const initial: Entry[] = attempt.questions.map((q) => ({
    id: -q.id,
    question: q.question,
    state: 'done',
    response: q.response,
  }))

  return (
    <div className="task-split">
      <section className="task-left" aria-label="Brief and worksheet">
        <p className="task-id">
          {task.id} · {task.companies.join(' · ')}
        </p>
        <h1>{task.title}</h1>
        <blockquote className="brief" aria-label="Brief">
          {task.brief}
        </blockquote>

        <div className="worksheet" aria-label="Worksheet">
          <div className="worksheet-head">
            <h2>Worksheet</h2>
            <span className="save-state">Attempt {attempt.id}</span>
            <SaveIndicator state={save} submitted={submitted} />
          </div>

          <label className="field-label" htmlFor="answer">
            Your answer for the analyst
          </label>
          <textarea
            id="answer"
            rows={6}
            value={answer}
            maxLength={10000}
            disabled={submitted}
            onChange={(e) => setAnswerDirty(e.target.value)}
          />

          <ChecksTable task={task} rows={rows} disabled={submitted} onChange={setRowsDirty} />

          <h3>Reflection</h3>
          {REFLECTIONS.map((r) => (
            <div key={r.key} className="reflection">
              <label className="field-label" htmlFor={`reflection-${r.key}`}>
                {r.label}
              </label>
              <textarea
                id={`reflection-${r.key}`}
                rows={3}
                maxLength={REFLECTION_MAX}
                value={reflections[r.key]}
                disabled={submitted}
                onChange={(e) => setReflectionsDirty({ ...reflections, [r.key]: e.target.value })}
              />
              <span className="counter">
                {reflections[r.key].length.toLocaleString('en-US')} / {REFLECTION_MAX.toLocaleString('en-US')}
              </span>
            </div>
          ))}

          {!submitted && (
            <div className="submit-row">
              <button type="button" className="primary" disabled={submitting} onClick={() => void submit()}>
                {submitting ? 'Submitting…' : 'Submit attempt'}
              </button>
              {submitError && (
                <span className="error" role="alert">
                  {submitError}
                </span>
              )}
            </div>
          )}
          {summary && <SummaryPanel summary={summary} onNewAttempt={onNewAttempt} />}
        </div>
      </section>

      <section className="task-right" aria-label="Tutor for this task">
        <h2>Tutor</h2>
        <p className="subtitle">
          Questions here are saved with this attempt, and so is every source you open. Check figures before you mark
          them verified.
        </p>
        <TutorChat
          ask={(q) => api.ask(q, attempt.id)}
          initial={initial}
          locked={submitted ? 'This attempt is submitted, so the tutor is closed for it.' : null}
          onCitationOpen={(c) => {
            if (!submitted) void api.citationOpened(attempt.id, c.chunkId).catch(() => undefined)
          }}
          inputLabel="Question for the tutor"
        />
      </section>
    </div>
  )
}

function SaveIndicator({ state, submitted }: { state: SaveState; submitted: boolean }) {
  let text = 'Changes save automatically'
  let cls = 'save-state'
  if (submitted) text = 'Submitted'
  else if (state === 'saving') text = 'Saving…'
  else if (state === 'saved') text = 'Saved'
  else if (typeof state === 'object') {
    text = `Not saved: ${state.error}`
    cls += ' save-error'
  }
  return (
    <span className={cls} role="status">
      {text}
    </span>
  )
}

function ChecksTable({
  task,
  rows,
  disabled,
  onChange,
}: {
  task: TaskDetail
  rows: Row[]
  disabled: boolean
  onChange: (rows: Row[]) => void
}) {
  const update = (key: number, patch: Partial<Row>) => onChange(rows.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  return (
    <div className="checks">
      <h3>Checks</h3>
      <p className="hint">
        Add a row for each figure or claim. Mark it verified only after you opened the source and the value matches.
      </p>
      {rows.length > 0 && (
        <table className="checks-table">
          <thead>
            <tr>
              <th scope="col">What you checked</th>
              <th scope="col">Value</th>
              <th scope="col">Status</th>
              <th scope="col">Note</th>
              <th scope="col">
                <span className="sr-only">Remove</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r, i) => (
              <tr key={r.key}>
                <td data-label="What you checked">
                  <select
                    aria-label={`Row ${i + 1} what you checked`}
                    value={r.checkId ?? ''}
                    disabled={disabled}
                    onChange={(e) => {
                      const id = e.target.value || null
                      const label = id ? (task.checks.find((c) => c.id === id)?.label ?? '') : ''
                      update(r.key, { checkId: id, label })
                    }}
                  >
                    {task.checks.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.label}
                      </option>
                    ))}
                    <option value="">Other…</option>
                  </select>
                  {r.checkId === null && (
                    <input
                      aria-label={`Row ${i + 1} label`}
                      placeholder="What is it?"
                      value={r.label}
                      maxLength={200}
                      disabled={disabled}
                      onChange={(e) => update(r.key, { label: e.target.value })}
                    />
                  )}
                </td>
                <td data-label="Value">
                  <input
                    aria-label={`Row ${i + 1} value`}
                    value={r.value}
                    maxLength={500}
                    disabled={disabled}
                    onChange={(e) => update(r.key, { value: e.target.value })}
                  />
                </td>
                <td data-label="Status">
                  <select
                    aria-label={`Row ${i + 1} status`}
                    className={`status-${r.status.toLowerCase()}`}
                    value={r.status}
                    disabled={disabled}
                    onChange={(e) => update(r.key, { status: e.target.value as CheckStatus })}
                  >
                    {STATUSES.map((s) => (
                      <option key={s.value} value={s.value}>
                        {s.label}
                      </option>
                    ))}
                  </select>
                </td>
                <td data-label="Note">
                  <input
                    aria-label={`Row ${i + 1} note`}
                    value={r.note}
                    maxLength={1000}
                    disabled={disabled}
                    onChange={(e) => update(r.key, { note: e.target.value })}
                  />
                </td>
                <td>
                  {!disabled && (
                    <button
                      type="button"
                      className="remove"
                      aria-label={`Remove row ${i + 1}`}
                      onClick={() => onChange(rows.filter((x) => x.key !== r.key))}
                    >
                      ×
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {!disabled && (
        <button
          type="button"
          disabled={rows.length >= 40}
          onClick={() => {
            const used = new Set(rows.map((r) => r.checkId))
            const next = task.checks.find((c) => !used.has(c.id))
            onChange([
              ...rows,
              {
                key: nextRowKey++,
                checkId: next?.id ?? null,
                label: next?.label ?? '',
                value: '',
                status: 'NOT_VERIFIED',
                note: '',
              },
            ])
          }}
        >
          Add check
        </button>
      )}
    </div>
  )
}

function SummaryPanel({ summary, onNewAttempt }: { summary: AttemptSummary; onNewAttempt: () => void }) {
  return (
    <section className="summary" aria-label="Attempt summary" aria-live="polite">
      <h3>Attempt submitted</h3>
      <ul>
        <li>
          {summary.questionsAsked} {summary.questionsAsked === 1 ? 'question' : 'questions'} asked;{' '}
          {summary.citationsOpened} {summary.citationsOpened === 1 ? 'source' : 'sources'} opened
        </li>
        <li>
          {summary.checks} {summary.checks === 1 ? 'check' : 'checks'}: {summary.verified} verified,{' '}
          {summary.notVerified} not verified, {summary.mistakesFound} mistakes found
        </li>
        <li>
          Answer: {summary.answerWords} words; reflections: {summary.reflectionsFilled} of 3
        </li>
      </ul>
      <button type="button" onClick={onNewAttempt}>
        Start a new attempt
      </button>
    </section>
  )
}
