import { useEffect, useState } from 'react'
import type { Source } from '../../api'
import { usePageTitle } from '../../components/usePageTitle'
import { fiscalPeriod } from './fiscalPeriod'
import './Info.css'


export function SourcesPage({ loadSources }: { loadSources: () => Promise<Source[]> }) {
  usePageTitle('Sources')
  const [sources, setSources] = useState<Source[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let live = true
    loadSources().then(
      (s) => {
        if (!live) return
        setSources(s)
        setError(null)
      },
      (e: Error) => live && setError(e.message),
    )
    return () => {
      live = false
    }
  }, [loadSources, attempt])

  return (
    <>
      <header className="page-head">
        <div>
          <span className="label">Course sources</span>
          <h1>Sources</h1>
          <p className="lead">The tutor answers only from these documents, and cites the one it used.</p>
        </div>
      </header>
      <p className="notice" role="note">
        Sources are curated by the builder and not expert approved.
      </p>

      {error && (
        <div className="error" role="alert">
          <span>{error}</span>
          <button type="button" className="btn btn-small" onClick={() => setAttempt((n) => n + 1)}>
            Retry
          </button>
        </div>
      )}
      {!sources && !error && (
        <div className="loading-block" role="status">
          <p className="muted">Loading sources...</p>
          <span className="progress-line" aria-hidden="true" />
        </div>
      )}
      {sources && sources.length === 0 && <p className="empty">No sources are loaded yet.</p>}
      {sources && sources.length > 0 && (
        <div className="table-wrap">
          <table className="table sources-table">
            <caption>
              {sources.length} {sources.length === 1 ? 'source' : 'sources'}, from the source registry
            </caption>
            <thead>
              <tr>
                <th scope="col">Company</th>
                <th scope="col">Document</th>
                <th scope="col">Fiscal year</th>
                <th scope="col">Form</th>
                <th scope="col">Added</th>
              </tr>
            </thead>
            <tbody>
              {sources.map((s) => (
                <tr key={s.id}>
                  <td>
                    {s.companyOrPublisher}
                    {s.seeded && <span className="tag seeded-tag">Demo data</span>}
                  </td>
                  <td>
                    {s.url ? (
                      <a href={s.url} target="_blank" rel="noreferrer">
                        {s.title}
                        <span className="sr-only"> (opens in a new tab)</span>
                      </a>
                    ) : (
                      s.title
                    )}
                  </td>
                  <td>{fiscalPeriod(s.period)}</td>
                  <td>{s.docType}</td>
                  <td className="nowrap">{s.dateAdded ?? 'Not given'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
