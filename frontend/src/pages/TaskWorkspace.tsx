import { useEffect, useId, useRef, useState } from 'react'
import type { Attempt, AttemptSummary, Reflections, TaskApi, TaskDetail } from '../api'
import { TutorChat, type Entry } from '../tutor/TutorChat'
import { ChecksTable } from './ChecksTable'
import { newRowKey, type Row } from './worksheetRows'
import { TaskSummary } from './TaskSummary'

const AUTOSAVE_MS = 800
const REFLECTION_MAX = 1500

const REFLECTIONS: { key: keyof Reflections; label: string }[] = [
  { key: 'aiHelped', label: 'Where did the AI help, and where did it fall short?' },
  { key: 'checked', label: 'What did you check against the filing, and what did you find?' },
  { key: 'nextTime', label: 'What would you do differently next time?' },
]

type SaveState = 'idle' | 'saving' | 'saved' | { error: string }

/** The task page split view: brief and worksheet on the left, a compact tutor on the right. */
export function TaskWorkspace({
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
  const [rows, setRows] = useState<Row[]>(() => attempt.checks.map((c) => ({ ...c, key: newRowKey() })))
  const [reflections, setReflections] = useState<Reflections>(attempt.reflections)
  const [save, setSave] = useState<SaveState>('idle')
  const [summary, setSummary] = useState<AttemptSummary | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const submitted = summary !== null || attempt.status === 'SUBMITTED'
  const answerId = useId()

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

  function saveNow() {
    setSave('saving')
    const p = api.saveAttempt(attempt.id, latest.current()).then(
      () => setSave('saved'),
      (e: Error) => setSave({ error: e.message }),
    )
    pending.current = p
    return p
  }

  useEffect(() => {
    if (!dirty.current || submitted) return
    const t = setTimeout(() => void saveNow(), AUTOSAVE_MS)
    return () => clearTimeout(t)
    // saveNow reads the latest worksheet through a ref, so it is not a dependency.
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
        <span className="label">
          {task.id} · {task.companies.join(' · ')}
        </span>
        <h1 className="task-title">{task.title}</h1>
        <blockquote className="brief" aria-label="Brief">
          {task.brief}
        </blockquote>

        <div className="card worksheet" aria-label="Worksheet">
          <div className="worksheet-head">
            <h2>Worksheet</h2>
            <span className="muted small">Attempt {attempt.id}</span>
            <SaveIndicator state={save} submitted={submitted} />
          </div>

          <label className="field-label" htmlFor={answerId}>
            Your answer for the analyst
          </label>
          <textarea
            id={answerId}
            className="field"
            rows={6}
            value={answer}
            maxLength={10000}
            disabled={submitted}
            onChange={(e) => setAnswerDirty(e.target.value)}
          />

          <ChecksTable task={task} rows={rows} disabled={submitted} onChange={setRowsDirty} />

          <h3 className="reflection-head">Reflection</h3>
          {REFLECTIONS.map((r) => (
            <div key={r.key} className="reflection">
              <label className="field-label" htmlFor={`reflection-${r.key}`}>
                {r.label}
              </label>
              <textarea
                id={`reflection-${r.key}`}
                className="field"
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
              <button
                type="button"
                className="btn"
                disabled={submitting || save === 'saving'}
                onClick={() => void saveNow()}
              >
                Save draft
              </button>
              <button type="button" className="btn btn-primary" disabled={submitting} onClick={() => void submit()}>
                {submitting ? 'Submitting…' : 'Submit task'}
              </button>
              {submitError && (
                <span className="error" role="alert">
                  {submitError}
                </span>
              )}
            </div>
          )}
          {summary && <TaskSummary summary={summary} onNewAttempt={onNewAttempt} />}
        </div>
      </section>

      <section className="task-right card" aria-label="Tutor for this task">
        <h2>Source Tutor</h2>
        <p className="muted small">
          Questions here are saved with this attempt, and so is every source you open.
        </p>
        <TutorChat
          compact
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
