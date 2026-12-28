import { Link } from 'react-router'
import { usePageTitle } from '../../components/usePageTitle'
import { DemoBox } from './DemoBox'
import { HeroDiagram } from './HeroDiagram'
import { StepCard } from './StepCard'
import './Home.css'

const STEPS: { label: string; title: string; text: string; facts: [string, string] }[] = [
  {
    label: '01 · ASK',
    title: 'Ask a source-locked tutor',
    text: 'Ask questions grounded in your course\'s real sources. Every answer shows its exact citation. If the sources do not say, the tutor replies "not in the sources".',
    facts: ['Real sources', 'Always cited'],
  },
  {
    label: '02 · DO',
    title: 'Do real tasks, check results',
    text: 'Do real tasks from the job with AI. Then check every result. Mark each number or claim Verified, Not verified, or Mistake found.',
    facts: ['Real work', 'Side-by-side check'],
  },
  {
    label: '03 · BUILD',
    title: 'Build, test and reflect',
    text: 'Build and test your own AI assistant. Tag its failures and write what you learned. Professors get a clear record of what each student did.',
    facts: ['Professor record', 'Gradable log'],
  },
]

export function HomePage() {
  usePageTitle()
  return (
    <div className="home">
      <section className="card hero" aria-labelledby="hero-title">
        <div className="hero-copy">
          <span className="label">PRAXIS LAB · COURSE WORKSPACE</span>
          <h1 id="hero-title" className="hero-title">
            Learn how AI is really used in your field, by doing real work.
          </h1>
          <p className="hero-text">
            Praxis Lab plugs into your course and works alongside the learning system your school already uses.
            Students ask a tutor that must show its source, do real tasks with AI and check every result, and build
            their own assistant. Professors get a clear, gradable record.
          </p>
          <div className="hero-actions">
            <Link className="btn btn-primary" to="/tutor">
              Try Source Tutor
            </Link>
            <Link className="btn" to="/tasks">
              Explore Real Tasks
            </Link>
          </div>
        </div>
        <HeroDiagram />
      </section>

      <section aria-label="How Praxis Lab works">
        <ol className="steps">
          {STEPS.map((s) => (
            <StepCard key={s.label} {...s} />
          ))}
        </ol>
      </section>

      <DemoBox />

      <p className="home-more muted small">
        Read <Link to="/how-it-works">how it works</Link> or see the <Link to="/sources">sources</Link>.
      </p>
    </div>
  )
}
