import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError, type Attempt, type TaskApi, type TaskDetail } from '../api'
import { Icon } from '../components/Icon'
import { usePageTitle } from '../components/usePageTitle'
import { storeAttemptId, storedAttemptId } from './attemptStorage'
import { TaskWorkspace } from './TaskWorkspace'
import './Tasks.css'

interface Loaded {
  task: TaskDetail
  attempt: Attempt
}

/** Finds the attempt saved for this task in this browser, or starts a new one. */
async function loadAttempt(api: TaskApi, taskId: string, fresh: boolean): Promise<Attempt> {
  const stored = fresh ? null : storedAttemptId(taskId)
  if (stored !== null) {
    try {
      return await api.getAttempt(stored)
    } catch (e) {
      if (!(e instanceof ApiError && e.status === 404)) throw e
    }
  }
  const attempt = await api.startAttempt(taskId)
  storeAttemptId(taskId, attempt.id)
  return attempt
}

/** /tasks/:taskId. Keyed by the task id, so moving to another task starts clean. */
export function TaskRoute({ api }: { api: TaskApi }) {
  const { taskId = '' } = useParams()
  return <TaskPage key={taskId} taskId={taskId} api={api} />
}

export function TaskPage({ taskId, api }: { taskId: string; api: TaskApi }) {
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reload, setReload] = useState<{ n: number; fresh: boolean }>({ n: 0, fresh: false })
  usePageTitle(loaded ? loaded.task.title : 'Job Task')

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
    <>
      <p className="crumb">
        <Link to="/tasks">
          <Icon name="back" /> All tasks
        </Link>
      </p>
      {error && (
        <div className="error" role="alert">
          <span>{error}</span>
          <button
            type="button"
            className="btn btn-small"
            onClick={() => setReload((r) => ({ n: r.n + 1, fresh: false }))}
          >
            Retry
          </button>
        </div>
      )}
      {!loaded && !error && (
        <div className="loading-block" role="status">
          <p className="muted">Loading task...</p>
          <span className="progress-line" aria-hidden="true" />
        </div>
      )}
      {loaded && (
        <TaskWorkspace
          key={loaded.attempt.id}
          task={loaded.task}
          attempt={loaded.attempt}
          api={api}
          onNewAttempt={() => setReload((r) => ({ n: r.n + 1, fresh: true }))}
        />
      )}
    </>
  )
}
