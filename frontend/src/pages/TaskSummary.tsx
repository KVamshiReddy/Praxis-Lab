import type { AttemptSummary } from '../api'

/** What the student did in a submitted attempt, from the backend's submit summary. */
export function TaskSummary({ summary, onNewAttempt }: { summary: AttemptSummary; onNewAttempt: () => void }) {
  return (
    <section className="summary" aria-label="Attempt summary" aria-live="polite">
      <h3>Task submitted</h3>
      <ul>
        <li>
          {summary.questionsAsked} {summary.questionsAsked === 1 ? 'question' : 'questions'} asked;{' '}
          {summary.citationsOpened} {summary.citationsOpened === 1 ? 'source' : 'sources'} opened
        </li>
        <li>
          {summary.checks} {summary.checks === 1 ? 'check' : 'checks'}: {summary.verified} verified,{' '}
          {summary.notVerified} not verified, {summary.mistakesFound} mistakes found
        </li>
        <li>
          Answer: {summary.answerWords} words; reflections: {summary.reflectionsFilled} of 3
        </li>
      </ul>
      <button type="button" className="btn btn-small" onClick={onNewAttempt}>
        Start a new attempt
      </button>
    </section>
  )
}
