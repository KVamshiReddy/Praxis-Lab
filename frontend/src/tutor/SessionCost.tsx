import type { StudentUsage } from '../api'
import { CapMeter } from './CapMeter'
import type { Entry } from './TutorChat'

/** Real values for this session: queries, tokens and cost from each reply, and the cap from the backend. */
export function SessionCost({ entries, usage }: { entries: Entry[]; usage: StudentUsage | 'error' | null }) {
  const done = entries.flatMap((e) => (e.state === 'done' ? [e.response] : []))
  const tokens = done.reduce((sum, r) => sum + r.usage.inputTokens + r.usage.outputTokens, 0)
  const cost = done.reduce((sum, r) => sum + Number(r.usage.costUsd), 0)
  return (
    <section className="session-cost" aria-label="Session cost">
      <h2 className="label">Session cost</h2>
      <dl>
        <div>
          <dt>Queries</dt>
          <dd>{entries.length}</dd>
        </div>
        <div>
          <dt>Tokens</dt>
          <dd>{tokens.toLocaleString('en-US')}</dd>
        </div>
        <div className="session-cost-total">
          <dt>Est. cost</dt>
          <dd>${cost.toFixed(4)}</dd>
        </div>
      </dl>
      <CapMeter usage={usage} />
    </section>
  )
}
