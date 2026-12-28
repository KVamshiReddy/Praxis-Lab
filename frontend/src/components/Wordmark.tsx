import { Logo } from './Logo'

/** The logo mark with "Praxis Lab" to its right, and an optional small line under the name. */
export function Wordmark({ subline }: { subline?: string }) {
  return (
    <span className="wordmark">
      <Logo size={28} />
      <span className="wordmark-text">
        <span className="wordmark-name">Praxis Lab</span>
        {subline && <span className="wordmark-sub">{subline}</span>}
      </span>
    </span>
  )
}
