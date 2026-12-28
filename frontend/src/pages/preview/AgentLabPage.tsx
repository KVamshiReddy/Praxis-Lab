import { useId, useState } from 'react'
import { PreviewNotice } from '../../components/PreviewNotice'
import { SampleTag } from '../../components/SampleTag'
import { usePageTitle } from '../../components/usePageTitle'
import { AGENT_COMPANIES, AGENT_CURRENT_STEP, AGENT_FAILURES, AGENT_SAMPLE, AGENT_STEPS } from './sampleData'
import './Preview.css'

const INSTRUCTIONS_MAX = 1200

export function AgentLabPage() {
  usePageTitle('Agent Lab')
  const [instructions, setInstructions] = useState(AGENT_SAMPLE.instructions)
  const [picked, setPicked] = useState<string[]>(AGENT_SAMPLE.companies)
  const jobId = useId()
  const instructionsId = useId()

  const toggle = (name: string) => setPicked((p) => (p.includes(name) ? p.filter((x) => x !== name) : [...p, name]))

  return (
    <>
      <PreviewNotice />
      <header className="page-head">
        <div>
          <span className="label">03 · Build</span>
          <h1>Agent Lab</h1>
          <p className="lead">Build your own AI assistant, test it, and write what you learned.</p>
        </div>
      </header>

      <ol className="stepper" aria-label="Agent Lab steps">
        {AGENT_STEPS.map((step, i) => {
          const state = i < AGENT_CURRENT_STEP ? 'done' : i === AGENT_CURRENT_STEP ? 'current' : 'todo'
          return (
            <li key={step} className={`stepper-item stepper-${state}`} aria-current={state === 'current' ? 'step' : undefined}>
              <span className="stepper-n">{i + 1}</span>
              <span>{step}</span>
              {state === 'done' && <span className="sr-only">(done)</span>}
            </li>
          )
        })}
      </ol>

      <div className="preview-grid">
        <section className="card" aria-labelledby="build-title">
          <div className="section-head">
            <h2 id="build-title">Build</h2>
            <SampleTag />
          </div>
          <form className="build-form" onSubmit={(e) => e.preventDefault()}>
            <label className="field-label" htmlFor={jobId}>
              Job
            </label>
            <input id={jobId} className="field" defaultValue={AGENT_SAMPLE.job} />

            <label className="field-label" htmlFor={instructionsId}>
              Instructions
            </label>
            <textarea
              id={instructionsId}
              className="field"
              rows={5}
              maxLength={INSTRUCTIONS_MAX}
              value={instructions}
              onChange={(e) => setInstructions(e.target.value)}
            />
            <span className="counter">
              {instructions.length.toLocaleString('en-US')} / {INSTRUCTIONS_MAX.toLocaleString('en-US')}
            </span>

            <fieldset className="company-picker">
              <legend className="field-label">Companies</legend>
              <div className="company-chips">
                {AGENT_COMPANIES.map((name) => (
                  <button
                    key={name}
                    type="button"
                    className="company-chip"
                    aria-pressed={picked.includes(name)}
                    onClick={() => toggle(name)}
                  >
                    {name}
                  </button>
                ))}
              </div>
            </fieldset>
            <p className="muted small">Preview only. Nothing here is saved or sent.</p>
          </form>
        </section>

        <section className="score-cards" aria-label="Scores">
          <ScoreCard title="Your own tests" score={AGENT_SAMPLE.ownTests} />
          <ScoreCard title="Questions you did not see" score={AGENT_SAMPLE.unseen} />
          <p className="muted small">
            Your own tests are easy to pass. Questions you did not see show how the assistant really does.
          </p>
        </section>
      </div>

      <section className="preview-section" aria-labelledby="failures-title">
        <div className="section-head">
          <h2 id="failures-title">Failures to tag</h2>
          <SampleTag />
        </div>
        <div className="table-wrap">
          <table className="table">
            <caption className="sr-only">Failures from the test run (sample data)</caption>
            <thead>
              <tr>
                <th scope="col">Question</th>
                <th scope="col">What went wrong</th>
                <th scope="col">Tag</th>
              </tr>
            </thead>
            <tbody>
              {AGENT_FAILURES.map((f) => (
                <tr key={f.question}>
                  <td>{f.question}</td>
                  <td className="muted">{f.wrong}</td>
                  <td>
                    <span className="tag">{f.tag}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  )
}

function ScoreCard({ title, score }: { title: string; score: { passed: number; total: number } }) {
  return (
    <div className="card score-card">
      <div className="section-head">
        <h3>{title}</h3>
        <SampleTag />
      </div>
      <p className="score">
        {score.passed} <span className="muted">of {score.total} passed</span>
      </p>
    </div>
  )
}
