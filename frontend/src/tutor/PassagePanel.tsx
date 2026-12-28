import type { Citation } from '../api'
import { parseHeader } from './citations'
import { PassageView } from './PassageView'

export interface ShownPassage {
  entryId: number
  citation: Citation
  answer: string
}

/** The right-hand "Source passage" panel on the tutor page. */
export function PassagePanel({ shown }: { shown: ShownPassage | null }) {
  const h = shown ? parseHeader(shown.citation.contextHeader) : null
  const heading = h ? [h.company, h.form, h.period].filter(Boolean).join(' · ') : ''
  return (
    <aside className="passage-panel" aria-label="Source passage">
      <p className="label">Source passage</p>
      {shown ? (
        // Keyed so a newly opened passage remounts and its highlight sweep plays once.
        <div key={`${shown.entryId}-${shown.citation.n}`} className="passage-panel-body">
          <h2 className="passage-panel-title">{heading || shown.citation.title || `Source ${shown.citation.n}`}</h2>
          <PassageView citation={shown.citation} answer={shown.answer} />
        </div>
      ) : (
        <p className="passage-empty">
          Open a citation in an answer to read the exact passage here. The cited figure is highlighted.
        </p>
      )}
    </aside>
  )
}
