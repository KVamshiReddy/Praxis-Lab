import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AnswerView } from './AnswerView'
import type { TutorResponse } from '../api'

const usage = { inputTokens: 5333, outputTokens: 33, costUsd: 0.000822 }

const answered: TutorResponse = {
  status: 'ANSWERED',
  reason: null,
  answer: "Apple's total net sales were $478,834 million in fiscal 2026 [1]. iPhone led [2].",
  citations: [
    {
      n: 1,
      chunkId: 16839,
      registryNo: 1,
      title: 'Apple 10-K FY2026',
      section: 'Item 8 Financial Statements',
      contextHeader: 'Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions',
      snippet: 'Table: Consolidated Statements of Operations Products | 2026 | 307,003 Services | 2026 | 171,831 Total net…',
      text: 'Table: Consolidated Statements of Operations\nProducts | 2026 | 307,003\nServices | 2026 | 171,831\nTotal net sales | 2026 | 478,834',
    },
    {
      n: 2,
      chunkId: 16900,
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
    expect(text.classList.contains('passage-text')).toBe(true)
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

  it('ABSTAINED: shows "Not answered"', () => {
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
    expect(screen.getByText('Not answered')).toBeTruthy()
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
    expect(screen.getByText('The question asks for investment advice.')).toBeTruthy()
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
    expect(screen.getByText("You've reached your cost cap.")).toBeTruthy()
    expect(screen.getByText(/usage limit/)).toBeTruthy()
  })

  it('shows tokens and cost in a gray usage line', () => {
    render(<AnswerView response={answered} />)
    const line = screen.getByText('5,333 input + 33 output tokens · $0.000822')
    expect(line.className).toBe('usage')
  })

  it('badges: Answered, Not answered, Refused', () => {
    const { unmount } = render(<AnswerView response={answered} />)
    expect(screen.getByText('Answered').className).toBe('badge badge-answered')
    unmount()
    render(<AnswerView response={{ ...answered, status: 'ABSTAINED', reason: 'NOTHING_RETRIEVED', answer: '', citations: [] }} />)
    expect(screen.getByText('Not answered').className).toBe('badge badge-abstained')
    expect(screen.getByText(/Try naming the company and the fiscal year/)).toBeTruthy()
  })

  it.each([
    ['MODEL_REFUSED', /declined: the question asks for advice, a prediction/, 'I can explain what filings say, not what to buy or sell.'],
    ['PROMPT_ATTACK', /tries to change or reveal the tutor's instructions/, /Ask about a company's filings instead/],
    ['PRICE_PREDICTION', /asks for a stock price prediction/, 'I can explain past results in the filings, not predict prices.'],
    ['COST_CAP_REACHED', /reached your cost cap/, /raise your cap/],
    ['SOMETHING_NEW', /The tutor declined this question/, /not what to buy or sell/],
  ])('REFUSED %s: gray badge, plain words and a help line', (reason, words, help) => {
    render(
      <AnswerView response={{ status: 'REFUSED', reason, answer: 'msg from backend', citations: [], usage: { inputTokens: 0, outputTokens: 0, costUsd: 0 } }} />,
    )
    expect(screen.getByText('Refused').className).toBe('badge badge-refused')
    expect(screen.getByText(words)).toBeTruthy()
    expect(screen.getByText(help)).toBeTruthy()
    expect(screen.queryByText(reason)).toBeNull()
  })

  it.each(['NO_CALCULATION', 'INPUT_NOT_IN_PASSAGES', 'WRONG_ARITHMETIC'])('ABSTAINED %s is explained in plain words', (reason) => {
    render(<AnswerView response={{ status: 'ABSTAINED', reason, answer: '', citations: [], usage }} />)
    expect(screen.getByText(/withheld/)).toBeTruthy()
    expect(screen.getByText('Try asking for each figure on its own, then compare them.')).toBeTruthy()
  })

  it('source chips under the answer show company, form, period and section, and open the passage', async () => {
    render(<AnswerView response={answered} />)
    const sources = screen.getByRole('list', { name: 'Sources' })
    expect(sources.textContent).toContain('1Apple Inc. · 10-K · FY ended 2026-09-26 · Item 8 Financial Statements')
    expect(sources.textContent).toContain('2Apple Inc. · 10-K · FY ended 2026-09-26 · Item 7 MD&A')
    await userEvent.click(screen.getByRole('button', { name: 'Open source 2: Apple Inc. · 10-K · FY ended 2026-09-26 · Item 7 MD&A' }))
    expect(screen.getByRole('region', { name: 'Passage 2' })).toBeTruthy()
  })

  it('highlights the answer figure and its table row in the opened passage', async () => {
    render(<AnswerView response={answered} />)
    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    const box = screen.getByLabelText('Passage 1 text')
    const marks = box.querySelectorAll('mark')
    expect([...marks].map((m) => m.textContent)).toEqual(['478,834'])
    expect(marks[0].closest('.hl-row')?.textContent).toBe('Total net sales | 2026 | 478,834')
    expect(box.querySelectorAll('.hl-row')).toHaveLength(1)
  })

  it('mutes the lines without a cited figure and keeps the cited line in ink', async () => {
    render(<AnswerView response={answered} />)
    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    const box = screen.getByLabelText('Passage 1 text')
    expect(box.className).toBe('passage-text has-cited')
    expect([...box.querySelectorAll('.cited-line')].map((l) => l.textContent)).toEqual(['Total net sales | 2026 | 478,834'])
  })

  it('does not mute anything when no figure in the passage is cited', async () => {
    render(<AnswerView response={answered} />)
    await userEvent.click(screen.getByRole('button', { name: 'Source 2' }))
    const box = screen.getByLabelText('Passage 2 text')
    expect(box.className).toBe('passage-text')
    expect(box.querySelectorAll('.cited-line')).toHaveLength(0)
  })

  describe('scrolling', () => {
    const props = ['offsetTop', 'offsetHeight', 'clientHeight'] as const
    const originals = props.map((p) => [p, Object.getOwnPropertyDescriptor(HTMLElement.prototype, p)] as const)
    afterEach(() => {
      for (const [p, d] of originals) {
        if (d) Object.defineProperty(HTMLElement.prototype, p, d)
        else delete (HTMLElement.prototype as unknown as Record<string, unknown>)[p]
      }
    })

    it('scrolls the passage box so the first highlight sits in its vertical middle', async () => {
      Object.defineProperty(HTMLElement.prototype, 'offsetTop', {
        configurable: true,
        get() {
          return this.tagName === 'MARK' ? 300 : 0
        },
      })
      Object.defineProperty(HTMLElement.prototype, 'offsetHeight', {
        configurable: true,
        get() {
          return this.tagName === 'MARK' ? 20 : 0
        },
      })
      Object.defineProperty(HTMLElement.prototype, 'clientHeight', {
        configurable: true,
        get() {
          return this.tagName === 'BLOCKQUOTE' ? 200 : 0
        },
      })
      render(<AnswerView response={answered} />)
      await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
      // 300 - (200 - 20) / 2: 90px of room above the figure and 90px below.
      expect(screen.getByLabelText('Passage 1 text').scrollTop).toBe(210)
    })

    it('does not scroll above the top when the highlight is near the start', async () => {
      Object.defineProperty(HTMLElement.prototype, 'offsetTop', {
        configurable: true,
        get() {
          return this.tagName === 'MARK' ? 30 : 0
        },
      })
      Object.defineProperty(HTMLElement.prototype, 'clientHeight', {
        configurable: true,
        get() {
          return this.tagName === 'BLOCKQUOTE' ? 200 : 0
        },
      })
      render(<AnswerView response={answered} />)
      await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
      expect(screen.getByLabelText('Passage 1 text').scrollTop).toBe(0)
    })
  })

  it('copies the answer with its citations as plain text', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    const user = userEvent.setup()
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } })
    render(<AnswerView response={answered} />)
    await user.click(screen.getByRole('button', { name: 'Copy answer' }))
    expect(writeText).toHaveBeenCalledWith(
      "Apple's total net sales were $478,834 million in fiscal 2026 [1]. iPhone led [2].\n\nSources:\n" +
        '[1] Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions (Apple 10-K FY2026)\n' +
        '[2] Apple Inc. | 10-K | FY ended 2026-09-26 | Item 7 MD&A (Apple 10-K FY2026)',
    )
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeTruthy()
  })

  it('reports an opened citation, from a chip or a source chip, but not when closing it', async () => {
    const onCitationOpen = vi.fn()
    render(<AnswerView response={answered} onCitationOpen={onCitationOpen} />)
    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    await userEvent.click(screen.getByRole('button', { name: /^Open source 2/ }))
    expect(onCitationOpen.mock.calls.map(([c]) => c.chunkId)).toEqual([16839, 16900])
  })

  it('panel mode: a chip asks the panel to show the passage instead of opening it under the answer', async () => {
    const onToggle = vi.fn()
    const onCitationOpen = vi.fn()
    const { rerender } = render(
      <AnswerView response={answered} onCitationOpen={onCitationOpen} panel={{ open: null, onToggle }} />,
    )
    await userEvent.click(screen.getByRole('button', { name: 'Source 2' }))
    expect(onToggle).toHaveBeenLastCalledWith(answered.citations[1])
    expect(onCitationOpen).toHaveBeenCalledWith(answered.citations[1])
    expect(screen.queryByRole('region', { name: 'Passage 2' })).toBeNull()

    rerender(<AnswerView response={answered} onCitationOpen={onCitationOpen} panel={{ open: 2, onToggle }} />)
    expect(screen.getByRole('button', { name: 'Source 2' }).getAttribute('aria-expanded')).toBe('true')
    await userEvent.click(screen.getByRole('button', { name: 'Source 2' }))
    expect(onToggle).toHaveBeenLastCalledWith(null)
    expect(onCitationOpen).toHaveBeenCalledTimes(1)
  })
})
