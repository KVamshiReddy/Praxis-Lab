import { useEffect, useState } from 'react'
import type { TaskApi, TaskCard } from './api'
import { Banner } from './Banner'

export function TasksPage({ api }: { api: TaskApi }) {
  const [tasks, setTasks] = useState<TaskCard[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let live = true
    api.listTasks().then(
      (t) => {
        if (!live) return
        setTasks(t)
        setError(null)
      },
      (e: Error) => live && setError(e.message),
    )
    return () => {
      live = false
    }
  }, [api, attempt])

  return (
    <main className="page" id="tasks">
      <Banner />
      <h1>Job Tasks</h1>
      <p className="subtitle">
        Do the job with AI: each task is a request from a senior analyst. Use the tutor, check every figure against
        the filing, and say what you verified.
      </p>
      {error && (
        <div className="error" role="alert">
          <span>{error}</span>
          <button type="button" onClick={() => setAttempt((n) => n + 1)}>
            Retry
          </button>
        </div>
      )}
      {!tasks && !error && <p className="cap-muted">Loading tasks…</p>}
      {tasks && (
        <ul className="task-cards" aria-label="Tasks">
          {tasks.map((t) => (
            <li key={t.id} className="task-card">
              <p className="task-id">{t.id}</p>
              <h2>{t.title}</h2>
              <p className="task-companies">{t.companies.join(' · ')}</p>
              <p className="task-teaser">{t.teaser}</p>
              <div className="task-card-foot">
                <span className="cap-muted">{t.checks} checks</span>
                <a className="button-link" href={`#tasks/${t.id}`} aria-label={`Open task ${t.id}: ${t.title}`}>
                  Open task
                </a>
              </div>
            </li>
          ))}
        </ul>
      )}
    </main>
  )
}
