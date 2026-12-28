import { Link } from 'react-router'

/**
 * Starter questions for the demo course. Each one passes in the backend's gold question set
 * (backend/config/gold-questions.yml), so it works with the seeded sources.
 */
const DEMO_COMPANIES = [
  { ticker: 'AAPL', name: 'Apple', question: "What were Apple's total net sales in fiscal 2026?" },
  { ticker: 'MSFT', name: 'Microsoft', question: "What was Microsoft's total revenue in fiscal 2026?" },
  { ticker: 'JPM', name: 'JPMorgan', question: "What was JPMorgan's net income in 2025?" },
  { ticker: 'WMT', name: 'Walmart', question: "What are Walmart's main risk factors?" },
  { ticker: 'PG', name: 'P&G', question: "What are P&G's reportable segments?" },
]

export function DemoBox() {
  return (
    <section className="card demo-box" aria-labelledby="demo-title">
      <div className="demo-head">
        <div>
          <h2 id="demo-title" className="label">
            TRY THE DEMO
          </h2>
          <p>Demo course: Equities research. Real SEC filings from five public companies.</p>
        </div>
        <span className="muted small">Demo example</span>
      </div>
      <ul className="demo-chips">
        {DEMO_COMPANIES.map((c) => (
          <li key={c.ticker}>
            <Link
              className="demo-chip"
              to={`/tutor?q=${encodeURIComponent(c.question)}`}
              aria-label={`${c.name}: ask "${c.question}"`}
              title={c.question}
            >
              <span className="demo-ticker">{c.ticker}</span>
              <span className="demo-name">{c.name}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
