import type { StudentUsage } from '../api'

/** Total used against the student's cost cap, from the backend. */
export function CapMeter({ usage }: { usage: StudentUsage | 'error' | null }) {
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
