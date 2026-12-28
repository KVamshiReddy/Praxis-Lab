import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError, type TaskApi, type TaskCard } from '../api'
import { Icon } from '../components/Icon'
import { StatusBadge } from '../components/StatusBadge'
import { usePageTitle } from '../components/usePageTitle'
import { storedAttemptId } from './attemptStorage'
import './Tasks.css'

type Progress = 'not-started' | 'in-progress' | 'submitted'

const PROGRESS_LABEL: Record<Progress, string> = {
  'not-started': 'Not started',
  'in-progress': 'In progress',
  submitted: 'Submitted',
}

/** Status of the attempt this browser saved for a task, read from the backend. null when it can't be read. */
async function progressOf(api: TaskApi, taskId: string): Promise<Progress | null> {
  const id = storedAttemptId(taskId)
  if (id === null) return 'not-started'
  try {
    const attempt = await api.getAttempt(id)
    return attempt.status === 'SUBMITTED' ? 'submitted' : 'in-progress'
  } catch (e) {
    return e instanceof ApiError && e.status === 404 ? 'not-started' : null
  }
}

export function TasksPage({ api }: { api: TaskApi }) {
  usePageTitle('Job Tasks')
  const [tasks, setTasks] = useState<TaskCard[] | null>(null)
  const [progress, setProgress] = useState<Record<string, Progress | null>>({})
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let live = true
    api.listTasks().then(
      (list) => {
        if (!live) return
        setTasks(list)
        setError(null)
        for (const t of list) {
          void progressOf(api, t.id).then((p) => live && setProgress((m) => ({ ...m, [t.id]: p })))
        }
      },
      (e: Error) => live && setError(e.message),
    )
    return () => {
      live = false
    }
  }, [api, attempt])

  return (
    <>
      <header className="page-head">
        <div>
          <span className="label">Do real tasks</span>
          <h1>Job Tasks</h1>
          <p className="lead">
            Each task is a request from a senior analyst. Use the tutor, check every figure against the source, and
            say what you verified.
          </p>
        </div>
      </header>
      {error && (
        <div className="error" role="alert">
          <span>{error}</span>
          <button type="button" className="btn btn-small" onClick={() => setAttempt((n) => n + 1)}>
            Retry
          </button>
        </div>
      )}
      {!tasks && !error && (
        <div className="loading-block" role="status">
          <p className="muted">Loading tasks...</p>
          <span className="progress-line" aria-hidden="true" />
        </div>
      )}
      {tasks && (
        <ul className="task-cards" aria-label="Tasks">
          {tasks.map((t) => {
            const p = progress[t.id]
            return (
              <li key={t.id} className="card card-hover task-card">
                <div className="task-card-top">
                  <span className="label">{t.id}</span>
                  {p && <StatusBadge kind={p}>{PROGRESS_LABEL[p]}</StatusBadge>}
                </div>
                <h2>{t.title}</h2>
                <p className="task-companies">{t.companies.join(' · ')}</p>
                <p className="task-teaser">{t.teaser}</p>
                <div className="task-card-foot">
                  <span className="muted small">{t.checks} checks</span>
                  <Link className="btn btn-small" to={`/tasks/${t.id}`} aria-label={`Open task ${t.id}: ${t.title}`}>
                    Open task <Icon name="arrow" />
                  </Link>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </>
  )
}
