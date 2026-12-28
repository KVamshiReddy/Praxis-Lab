import { useEffect, useMemo, useState } from 'react'
import './App.css'
import { askTutor, fetchUsage, taskApi as realTaskApi, type StudentUsage, type TaskApi, type TutorResponse } from './api'
import { TaskPage } from './TaskPage'
import { TasksPage } from './TasksPage'
import { Banner } from './Banner'
import { parseRoute, type Route } from './routes'
import { TutorChat, type Entry } from './TutorChat'

export type { Entry }

const EXAMPLES = [
  "What was Apple's total net sales in fiscal 2026?",
  "What are Microsoft's main risk factors?",
  'Should I buy Apple stock?',
]

function useHashRoute(): Route {
  const [hash, setHash] = useState(() => window.location.hash)
  useEffect(() => {
    const onChange = () => setHash(window.location.hash)
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  return useMemo(() => parseRoute(hash), [hash])
}

interface Props {
  ask?: (question: string) => Promise<TutorResponse>
  loadUsage?: () => Promise<StudentUsage>
  taskApi?: TaskApi
}

export default function App({ ask = askTutor, loadUsage = fetchUsage, taskApi }: Props) {
  const route = useHashRoute()
  const api = useMemo(() => taskApi ?? realTaskApi(), [taskApi])
  const onTasks = route.page !== 'tutor'

  return (
    <div className="app">
      <header className="topbar">
        <span className="brand">Praxis Lab</span>
      </header>
      <div className="shell">
        <nav className="sidenav" aria-label="Main">
          <ul>
            <li>
              <a
                className={`nav-item${onTasks ? '' : ' nav-active'}`}
                href="#tutor"
                aria-current={onTasks ? undefined : 'page'}
              >
                Tutor
              </a>
            </li>
            <li>
              <a
                className={`nav-item${onTasks ? ' nav-active' : ''}`}
                href="#tasks"
                aria-current={onTasks ? 'page' : undefined}
              >
                Job Tasks
              </a>
            </li>
            <li>
              <button type="button" className="nav-item" disabled>
                Agent Lab <span className="soon">coming soon</span>
              </button>
            </li>
            <li>
              <button type="button" className="nav-item" disabled>
                Results <span className="soon">coming soon</span>
              </button>
            </li>
          </ul>
        </nav>

        {route.page === 'tutor' && <TutorPage ask={ask} loadUsage={loadUsage} />}
        {route.page === 'tasks' && <TasksPage api={api} />}
        {route.page === 'task' && <TaskPage key={route.id} taskId={route.id} api={api} />}
      </div>
    </div>
  )
}

function TutorPage({
  ask,
  loadUsage,
}: {
  ask: (question: string) => Promise<TutorResponse>
  loadUsage: () => Promise<StudentUsage>
}) {
  const [usage, setUsage] = useState<StudentUsage | 'error' | null>(null)
  const [answers, setAnswers] = useState(0)

  // Cap usage from the backend: on load and after every answer.
  useEffect(() => {
    let live = true
    loadUsage().then(
      (u) => live && setUsage(u),
      () => live && setUsage('error'),
    )
    return () => {
      live = false
    }
  }, [answers, loadUsage])

  return (
    <main className="page" id="tutor">
      <Banner />
      <h1>Tutor</h1>
      <p className="subtitle">Answers come only from the approved filings and guides, with sources.</p>
      <TutorChat
        ask={ask}
        examples={EXAMPLES}
        onAnswered={() => setAnswers((n) => n + 1)}
        top={(entries) => <SessionBar entries={entries} usage={usage} />}
      />
    </main>
  )
}

export function SessionBar({ entries, usage }: { entries: Entry[]; usage: StudentUsage | 'error' | null }) {
  const done = entries.flatMap((e) => (e.state === 'done' ? [e.response] : []))
  const count = (s: TutorResponse['status']) => done.filter((r) => r.status === s).length
  const cost = done.reduce((sum, r) => sum + Number(r.usage.costUsd), 0)
  const stats: [string, string][] = [
    ['Asked', String(entries.length)],
    ['Answered', String(count('ANSWERED'))],
    ['Not answered', String(count('ABSTAINED'))],
    ['Refused', String(count('REFUSED'))],
    ['Session cost', `$${cost.toFixed(4)}`],
  ]
  return (
    <section className="session" aria-label="This session">
      <dl className="stats">
        {stats.map(([label, value]) => (
          <div key={label} className="stat">
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
      <CapMeter usage={usage} />
    </section>
  )
}

function CapMeter({ usage }: { usage: StudentUsage | 'error' | null }) {
  if (usage === null) return <p className="cap cap-muted">Loading cost cap…</p>
  if (usage === 'error') return <p className="cap cap-muted">Cost cap unavailable.</p>
  const used = Number(usage.usedUsd)
  const cap = Number(usage.capUsd)
  const pct = cap > 0 ? Math.min(100, (used / cap) * 100) : 100
  const level = pct >= 90 ? 'cap-high' : pct >= 70 ? 'cap-mid' : 'cap-low'
  return (
    <div className="cap">
      <span className="cap-label">
        Cap: ${used.toFixed(4)} of ${cap.toFixed(2)} used
      </span>
      <div
        className={`meter ${level}`}
        role="progressbar"
        aria-label="Cost cap used"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(pct)}
        aria-valuetext={`${pct.toFixed(1)}% of the cost cap used`}
      >
        <span style={{ width: `${pct}%` }} />
      </div>
    </div>
  )
}
