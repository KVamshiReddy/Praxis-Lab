import { PreviewNotice } from '../../components/PreviewNotice'
import { SampleTag } from '../../components/SampleTag'
import { StatusBadge } from '../../components/StatusBadge'
import { usePageTitle } from '../../components/usePageTitle'
import { PROFESSOR_FLAGS, PROFESSOR_REFLECTION, PROFESSOR_STATS, PROFESSOR_WORKSHEET } from './sampleData'
import './Preview.css'

const CHECK_LABEL = { VERIFIED: 'Verified', NOT_VERIFIED: 'Not verified', MISTAKE_FOUND: 'Mistake found' } as const

export function ProfessorViewPage() {
  usePageTitle('Professor View')
  return (
    <>
      <PreviewNotice />
      <header className="page-head">
        <div>
          <span className="label">Professor record</span>
          <h1>Professor View</h1>
          <p className="lead">See what each student did, what they checked, and where to look closer.</p>
        </div>
      </header>

      <section aria-label="Class summary" className="preview-section">
        <div className="section-head">
          <h2>Class summary</h2>
          <SampleTag />
        </div>
        <ul className="stat-cards">
          {PROFESSOR_STATS.map((s) => (
            <li key={s.label} className="card stat-card">
              <span className="stat-value">{s.value}</span>
              <span className="muted small">{s.label}</span>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="flags-title" className="preview-section">
        <div className="section-head">
          <h2 id="flags-title">Flags to look at</h2>
          <SampleTag />
        </div>
        <ul className="card flag-list">
          {PROFESSOR_FLAGS.map((f) => (
            <li key={f}>{f}</li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="worksheet-title" className="preview-section">
        <div className="section-head">
          <h2 id="worksheet-title">Student A worksheet</h2>
          <SampleTag />
        </div>
        <div className="table-wrap">
          <table className="table">
            <caption className="sr-only">Student A worksheet (sample data)</caption>
            <thead>
              <tr>
                <th scope="col">Item</th>
                <th scope="col">Student value</th>
                <th scope="col">Source value</th>
                <th scope="col">Check</th>
                <th scope="col">Source opened</th>
              </tr>
            </thead>
            <tbody>
              {PROFESSOR_WORKSHEET.map((r) => (
                <tr key={r.check}>
                  <td>{r.check}</td>
                  <td>{r.student}</td>
                  <td>{r.source}</td>
                  <td>
                    <StatusBadge kind={r.status.toLowerCase()}>{CHECK_LABEL[r.status]}</StatusBadge>
                  </td>
                  <td>{r.opened ? 'Yes' : <span className="flag-text">No</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <section aria-labelledby="reflection-title" className="preview-section">
        <div className="section-head">
          <h2 id="reflection-title">Reflection</h2>
          <SampleTag />
        </div>
        <dl className="card reflection-block">
          <dt>Where did the AI help, and where did it fall short?</dt>
          <dd>{PROFESSOR_REFLECTION.aiHelped}</dd>
          <dt>What did you check against the filing, and what did you find?</dt>
          <dd>{PROFESSOR_REFLECTION.checked}</dd>
          <dt>What would you do differently next time?</dt>
          <dd>{PROFESSOR_REFLECTION.nextTime}</dd>
        </dl>
      </section>
    </>
  )
}
