import { usePageTitle } from '../../components/usePageTitle'
import './Info.css'

const BLOCKS = [
  {
    title: 'Cite or abstain',
    text: 'The tutor answers only from the course sources. Every answer cites the passage it came from. If the sources do not say, the tutor says so instead of guessing. A reply with no valid citation is held back.',
  },
  {
    title: 'No investment advice',
    text: 'The tutor explains what the sources say. It does not tell anyone to buy, sell or hold a security, and it does not predict prices. Questions that ask for advice are refused, with a short reason.',
  },
  {
    title: 'A spending cap for every student',
    text: 'Every question to the model is logged with its tokens and cost. Each student has a spending cap. The cap is checked before each question, and the tutor stops when the cap is reached.',
  },
  {
    title: 'Honest scores',
    text: 'The tutor is tested on a fixed set of questions and on questions it has not seen before. Failures are kept in the report, not hidden. Pages that are not built yet are marked Preview and show sample data.',
  },
]

export function HowItWorksPage() {
  usePageTitle('How it works')
  return (
    <>
      <header className="page-head">
        <div>
          <span className="label">How it works</span>
          <h1>How Praxis Lab works</h1>
          <p className="lead">Four rules that hold on every page.</p>
        </div>
      </header>
      <ul className="info-blocks">
        {BLOCKS.map((b, i) => (
          <li key={b.title} className="card info-block">
            <span className="label">{String(i + 1).padStart(2, '0')}</span>
            <h2>{b.title}</h2>
            <p className="muted">{b.text}</p>
          </li>
        ))}
      </ul>
    </>
  )
}
