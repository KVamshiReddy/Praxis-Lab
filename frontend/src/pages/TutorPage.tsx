import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import type { Citation, Source, StudentUsage, TutorResponse } from '../api'
import { RailSlot } from '../components/RailSlot'
import { usePageTitle } from '../components/usePageTitle'
import { corpusLabel, firstCited } from '../tutor/corpus'
import { PassagePanel, type ShownPassage } from '../tutor/PassagePanel'
import { SessionCost } from '../tutor/SessionCost'
import { TutorChat } from '../tutor/TutorChat'

/** Questions that work with the demo sources (they pass in the gold question set), and one the tutor refuses. */
const TUTOR_EXAMPLES = [
  "What were Apple's total net sales in fiscal 2026?",
  "What are Walmart's main risk factors?",
  'Should I buy Apple stock?',
]

interface Props {
  ask: (question: string) => Promise<TutorResponse>
  loadUsage: () => Promise<StudentUsage>
  loadSources: () => Promise<Source[]>
}

export function TutorPage({ ask, loadUsage, loadSources }: Props) {
  usePageTitle('Source Tutor')
  const [params] = useSearchParams()
  const [usage, setUsage] = useState<StudentUsage | 'error' | null>(null)
  const [answers, setAnswers] = useState(0)
  const [corpus, setCorpus] = useState<string | null>(null)
  const [shown, setShown] = useState<ShownPassage | null>(null)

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

  // The corpus chip counts the real source registry; if it can't be read, the chip is left out.
  useEffect(() => {
    let live = true
    loadSources().then(
      (s) => live && setCorpus(corpusLabel(s)),
      () => undefined,
    )
    return () => {
      live = false
    }
  }, [loadSources])

  const show = (entryId: number, citation: Citation | null, answer: string) =>
    setShown(citation ? { entryId, citation, answer } : null)

  return (
    <div className="tutor-layout">
      <section className="tutor-main" aria-labelledby="tutor-title">
        <header className="page-head tutor-head">
          <div>
            <h1 id="tutor-title">Source Tutor</h1>
            <p className="lead">Answers come only from the course sources, and every answer shows its source.</p>
          </div>
          {corpus && <span className="tag corpus-chip">{corpus}</span>}
        </header>
        <TutorChat
          ask={ask}
          examples={TUTOR_EXAMPLES}
          initialQuestion={params.get('q') ?? ''}
          onAnswered={(entry) => {
            setAnswers((n) => n + 1)
            // Open the first cited passage, so the source is on screen next to the answer.
            const r = entry.response
            const n = r.status === 'ANSWERED' ? firstCited(r.answer, r.citations.map((c) => c.n)) : null
            const c = r.citations.find((x) => x.n === n)
            if (c) show(entry.id, c, r.answer)
          }}
          passagePanel={{
            open: shown && { entryId: shown.entryId, n: shown.citation.n },
            onToggle: show,
          }}
          top={(entries) => (
            <RailSlot>
              <SessionCost entries={entries} usage={usage} />
            </RailSlot>
          )}
        />
      </section>
      <PassagePanel shown={shown} />
    </div>
  )
}
