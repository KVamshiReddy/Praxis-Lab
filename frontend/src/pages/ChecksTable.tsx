import type { CheckStatus, TaskDetail } from '../api'
import { newRowKey, type Row } from './worksheetRows'

const STATUSES: { value: CheckStatus; label: string }[] = [
  { value: 'NOT_VERIFIED', label: 'Not verified' },
  { value: 'VERIFIED', label: 'Verified' },
  { value: 'MISTAKE_FOUND', label: 'Mistake found' },
]

/** The worksheet table: one row per figure or claim, each marked Verified, Not verified or Mistake found. */
export function ChecksTable({
  task,
  rows,
  disabled,
  onChange,
}: {
  task: TaskDetail
  rows: Row[]
  disabled: boolean
  onChange: (rows: Row[]) => void
}) {
  const update = (key: number, patch: Partial<Row>) => onChange(rows.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  return (
    <div className="checks">
      <h3>Checks</h3>
      <p className="hint">
        Open the source before you mark a number Verified. Your professor can see whether you did.
      </p>
      {rows.length > 0 && (
        <div className="table-wrap">
          <table className="table checks-table">
            <thead>
              <tr>
                <th scope="col">What you checked</th>
                <th scope="col">Value</th>
                <th scope="col">Check</th>
                <th scope="col">Note</th>
                <th scope="col">
                  <span className="sr-only">Remove</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={r.key}>
                  <td data-label="What you checked">
                    <select
                      className="field"
                      aria-label={`Row ${i + 1} what you checked`}
                      value={r.checkId ?? ''}
                      disabled={disabled}
                      onChange={(e) => {
                        const id = e.target.value || null
                        const label = id ? (task.checks.find((c) => c.id === id)?.label ?? '') : ''
                        update(r.key, { checkId: id, label })
                      }}
                    >
                      {task.checks.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.label}
                        </option>
                      ))}
                      <option value="">Other…</option>
                    </select>
                    {r.checkId === null && (
                      <input
                        className="field"
                        aria-label={`Row ${i + 1} label`}
                        placeholder="What is it?"
                        value={r.label}
                        maxLength={200}
                        disabled={disabled}
                        onChange={(e) => update(r.key, { label: e.target.value })}
                      />
                    )}
                  </td>
                  <td data-label="Value">
                    <input
                      className="field"
                      aria-label={`Row ${i + 1} value`}
                      value={r.value}
                      maxLength={500}
                      disabled={disabled}
                      onChange={(e) => update(r.key, { value: e.target.value })}
                    />
                  </td>
                  <td data-label="Check">
                    <select
                      aria-label={`Row ${i + 1} status`}
                      className={`field status-select status-${r.status.toLowerCase()}`}
                      value={r.status}
                      disabled={disabled}
                      onChange={(e) => update(r.key, { status: e.target.value as CheckStatus })}
                    >
                      {STATUSES.map((s) => (
                        <option key={s.value} value={s.value}>
                          {s.label}
                        </option>
                      ))}
                    </select>
                  </td>
                  <td data-label="Note">
                    <input
                      className="field"
                      aria-label={`Row ${i + 1} note`}
                      value={r.note}
                      maxLength={1000}
                      disabled={disabled}
                      onChange={(e) => update(r.key, { note: e.target.value })}
                    />
                  </td>
                  <td className="remove-cell">
                    {!disabled && (
                      <button
                        type="button"
                        className="btn btn-ghost btn-small remove"
                        aria-label={`Remove row ${i + 1}`}
                        onClick={() => onChange(rows.filter((x) => x.key !== r.key))}
                      >
                        ×
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {!disabled && (
        <button
          type="button"
          className="btn btn-small"
          disabled={rows.length >= 40}
          onClick={() => {
            const used = new Set(rows.map((r) => r.checkId))
            const next = task.checks.find((c) => !used.has(c.id))
            onChange([
              ...rows,
              {
                key: newRowKey(),
                checkId: next?.id ?? null,
                label: next?.label ?? '',
                value: '',
                status: 'NOT_VERIFIED',
                note: '',
              },
            ])
          }}
        >
          Add check
        </button>
      )}
    </div>
  )
}
