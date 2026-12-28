import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { AnswerView } from './AnswerView'
import type { TutorResponse } from './api'

const usage = { inputTokens: 5333, outputTokens: 33, costUsd: 0.000822 }

const answered: TutorResponse = {
  status: 'ANSWERED',
  reason: null,
  answer: "Apple's total net sales were $478,834 million in fiscal 2026 [1]. iPhone led [2].",
  citations: [
    {
      n: 1,
      registryNo: 1,
      title: 'Apple 10-K FY2026',
      section: 'Item 8 Financial Statements',
      contextHeader: 'Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions',
      snippet: 'Table: Consolidated Statements of Operations Products | 2026 | 307,003 Services | 2026 | 171,831 Total net…',
      text: 'Table: Consolidated Statements of Operations\nProducts | 2026 | 307,003\nServices | 2026 | 171,831\nTotal net sales | 2026 | 478,834',
    },
    {
      n: 2,
      registryNo: 1,
      title: 'Apple 10-K FY2026',
      section: 'Item 7 MD&A',
      contextHeader: 'Apple Inc. | 10-K | FY ended 2026-09-26 | Item 7 MD&A',
      snippet: 'iPhone net sales increased during 2026.',
      text: 'iPhone net sales increased during 2026.',
    },
  ],
  usage,
}

describe('AnswerView', () => {
  it('ANSWERED: shows the text with chips, and a chip opens its passage', async () => {
    render(<AnswerView response={answered} />)
    expect(screen.getByText(/total net sales were \$478,834 million/)).toBeTruthy()
    expect(screen.queryByRole('region', { name: 'Passage 1' })).toBeNull()

    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    const passage = screen.getByRole('region', { name: 'Passage 1' })
    expect(passage.textContent).toContain('Apple Inc.')
    expect(passage.textContent).toContain('10-K')
    expect(passage.textContent).toContain('FY ended 2026-09-26')
    expect(passage.textContent).toContain('Item 8 Financial Statements')
    // The full text, not the 240-character snippet, in its own scrollable box with line breaks kept.
    const text = screen.getByLabelText('Passage 1 text')
    expect(text.className).toBe('passage-text')
    expect(text.textContent).toBe(
      'Table: Consolidated Statements of Operations\nProducts | 2026 | 307,003\nServices | 2026 | 171,831\nTotal net sales | 2026 | 478,834',
    )
    expect(passage.textContent).not.toContain('Total net…')

    await userEvent.click(screen.getByRole('button', { name: 'Source 2' }))
    expect(screen.queryByRole('region', { name: 'Passage 1' })).toBeNull()
    expect(screen.getByRole('region', { name: 'Passage 2' }).textContent).toContain('Item 7 MD&A')

    await userEvent.click(screen.getByRole('button', { name: 'Source 2' }))
    expect(screen.queryByRole('region', { name: 'Passage 2' })).toBeNull()
  })

  it('shows a cut passage as the backend sent it, ending in "..."', async () => {
    const long = 'Risk. '.repeat(700).slice(0, 4000) + '...'
    render(
      <AnswerView
        response={{ ...answered, answer: 'Apple lists many risks [1].', citations: [{ ...answered.citations[0], text: long }] }}
      />,
    )
    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    const text = screen.getByLabelText('Passage 1 text').textContent ?? ''
    expect(text).toHaveLength(4003)
    expect(text.endsWith('...')).toBe(true)
  })

  it('ABSTAINED: shows "Not in the approved base"', () => {
    render(
      <AnswerView
        response={{
          status: 'ABSTAINED',
          reason: 'NOT_IN_BASE',
          answer: "Not in the approved base: the approved sources don't answer this question.",
          citations: [],
          usage,
        }}
      />,
    )
    expect(screen.getByText('Not in the approved base')).toBeTruthy()
    expect(screen.getByText("The passages found don't contain the answer.")).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('REFUSED for investment advice: plain-words reason and message', () => {
    render(
      <AnswerView
        response={{
          status: 'REFUSED',
          reason: 'INVESTMENT_ADVICE',
          answer: "I can't give investment advice or predict prices.",
          citations: [],
          usage: { inputTokens: 0, outputTokens: 0, costUsd: 0 },
        }}
      />,
    )
    expect(screen.getByText('Refused: Investment advice')).toBeTruthy()
    expect(screen.getByText("I can't give investment advice or predict prices.")).toBeTruthy()
    expect(screen.getByText('0 input + 0 output tokens · $0.000000')).toBeTruthy()
  })

  it('REFUSED for the cost cap: plain-words reason and the cap message', () => {
    render(
      <AnswerView
        response={{
          status: 'REFUSED',
          reason: 'COST_CAP_REACHED',
          answer: 'You have reached your usage limit ($1 used of $1).',
          citations: [],
          usage: { inputTokens: 0, outputTokens: 0, costUsd: 0 },
        }}
      />,
    )
    expect(screen.getByText('Refused: Cost cap reached')).toBeTruthy()
    expect(screen.getByText(/usage limit/)).toBeTruthy()
  })

  it('shows tokens and cost in a gray usage line', () => {
    render(<AnswerView response={answered} />)
    const line = screen.getByText('5,333 input + 33 output tokens · $0.000822')
    expect(line.className).toBe('usage')
  })
})
