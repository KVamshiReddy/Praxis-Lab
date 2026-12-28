import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import App from './App'
import { askTutor, fetchSources, fetchUsage, TutorError, type Source, type StudentUsage, type TutorResponse } from './api'
import { BANNER_TEXT } from './components/Banner'
import { SessionCost } from './tutor/SessionCost'
import type { Entry } from './tutor/TutorChat'

const refused: TutorResponse = {
  status: 'REFUSED',
  reason: 'INVESTMENT_ADVICE',
  answer: "I can't give investment advice.",
  citations: [],
  usage: { inputTokens: 0, outputTokens: 0, costUsd: 0 },
}

const usage: StudentUsage = { studentId: 1, usedUsd: 0.25, capUsd: 1, remainingUsd: 0.75 }

const answered: TutorResponse = {
  status: 'ANSWERED',
  reason: null,
  answer: "Apple's total net sales were $478,834 million in fiscal 2026 [1].",
  citations: [
    {
      n: 1,
      chunkId: 16839,
      registryNo: 1,
      title: 'Apple 10-K FY2026',
      section: 'Item 8 Financial Statements',
      contextHeader: 'Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions',
      snippet: 'Total net sales | 2026 | 478,834',
      text: 'Table: Consolidated Statements of Operations\nTotal net sales | 2026 | 478,834',
    },
  ],
  usage: { inputTokens: 100, outputTokens: 10, costUsd: 0.0012 },
}

const sources = [
  { id: 1, docType: '10-K' },
  { id: 2, docType: '10-Q' },
  { id: 3, docType: '10-K' },
  { id: 4, docType: 'guide' },
] as Source[]

function openTutor(props: Partial<Parameters<typeof App>[0]> = {}, path = '/tutor') {
  window.history.replaceState(null, '', path)
  return render(
    <App
      ask={vi.fn()}
      loadUsage={vi.fn().mockResolvedValue(usage)}
      loadSources={vi.fn().mockResolvedValue(sources)}
      {...props}
    />,
  )
}

describe('Source Tutor', () => {
  it('shows the banner and disables Send when the box is empty', () => {
    openTutor()
    expect(screen.getByRole('note').textContent).toBe(BANNER_TEXT)
    expect((screen.getByRole('button', { name: 'Send' }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/Answers require a direct filing citation/)).toBeTruthy()
    expect(screen.getByText(/No buy, sell or hold advice\./)).toBeTruthy()
  })

  it('disables Send while loading, shows "Looking in the sources...", then the answer', async () => {
    let resolve!: (r: TutorResponse) => void
    const ask = vi.fn(() => new Promise<TutorResponse>((r) => (resolve = r)))
    openTutor({ ask })
    await userEvent.type(screen.getByLabelText('Question'), 'Should I buy Apple stock?')
    await userEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(screen.getByText('Looking in the sources...')).toBeTruthy()
    expect(document.querySelector('.looking .progress-line')).toBeTruthy()
    expect((screen.getByRole('button', { name: 'Sending…' }) as HTMLButtonElement).disabled).toBe(true)
    resolve(refused)
    expect(await screen.findByText('The question asks for investment advice.')).toBeTruthy()
    expect(screen.getByText('Refused').className).toBe('badge badge-refused')
    expect(screen.queryByText('Looking in the sources...')).toBeNull()
  })

  it('shows an error with a retry that asks again', async () => {
    const ask = vi
      .fn()
      .mockRejectedValueOnce(new TutorError('unavailable', 'The tutor model is unavailable right now.', 503))
      .mockResolvedValueOnce(refused)
    openTutor({ ask })
    await userEvent.click(screen.getByRole('button', { name: 'Should I buy Apple stock?' }))
    expect((await screen.findByRole('alert')).textContent).toContain('unavailable')
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByText('The question asks for investment advice.')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(ask).toHaveBeenCalledTimes(2)
  })

  it('announces answers politely', () => {
    openTutor()
    expect(screen.getByRole('list', { name: 'Questions and answers' }).getAttribute('aria-live')).toBe('polite')
  })

  it('shows the corpus chip counted from the source registry', async () => {
    openTutor()
    expect(await screen.findByText('Corpus: 2 SEC 10-Ks, 1 SEC 10-Q')).toBeTruthy()
  })

  it('leaves the corpus chip out when the sources cannot be read', async () => {
    openTutor({ loadSources: vi.fn().mockRejectedValue(new Error('down')) })
    await screen.findByText('Cap: $0.2500 of $1.00 used')
    expect(screen.queryByText(/^Corpus:/)).toBeNull()
  })

  it('opens the first cited passage in the right panel when an answer arrives, with the figure highlighted', async () => {
    openTutor({ ask: vi.fn().mockResolvedValue(answered) })
    const panel = screen.getByRole('complementary', { name: 'Source passage' })
    expect(panel.textContent).toContain('Open a citation')
    await userEvent.click(screen.getByRole('button', { name: "What were Apple's total net sales in fiscal 2026?" }))
    expect(await within(panel).findByRole('heading', { name: 'Apple Inc. · 10-K · FY ended 2026-09-26' })).toBeTruthy()
    const marks = within(panel).getByLabelText('Passage 1 text').querySelectorAll('mark')
    expect([...marks].map((m) => m.textContent)).toEqual(['478,834'])
    // The passage is in the panel, not repeated under the answer.
    expect(screen.getAllByRole('region', { name: 'Passage 1' })).toHaveLength(1)
    expect(screen.getByRole('button', { name: 'Source 1' }).getAttribute('aria-expanded')).toBe('true')

    await userEvent.click(screen.getByRole('button', { name: 'Source 1' }))
    expect(screen.queryByRole('region', { name: 'Passage 1' })).toBeNull()
    expect(panel.textContent).toContain('Open a citation')
  })

  it('starts with the question from the link (?q=) in the box, without sending it', () => {
    const ask = vi.fn()
    openTutor({ ask }, `/tutor?q=${encodeURIComponent("What are P&G's reportable segments?")}`)
    expect((screen.getByLabelText('Question') as HTMLTextAreaElement).value).toBe("What are P&G's reportable segments?")
    expect(ask).not.toHaveBeenCalled()
  })

  it('shows the session cost card in the rail and refreshes the cap after each answer', async () => {
    const loadUsage = vi
      .fn()
      .mockResolvedValueOnce(usage)
      .mockResolvedValueOnce({ ...usage, usedUsd: 0.9512 })
    openTutor({ ask: vi.fn().mockResolvedValue(answered), loadUsage })
    const rail = screen.getByRole('complementary', { name: 'Side menu' })
    const card = within(rail).getByRole('region', { name: 'Session cost' })
    expect(await within(card).findByText('Cap: $0.2500 of $1.00 used')).toBeTruthy()
    expect(within(card).getByRole('progressbar', { name: 'Cost cap used' }).getAttribute('aria-valuenow')).toBe('25')

    await userEvent.click(screen.getByRole('button', { name: "What were Apple's total net sales in fiscal 2026?" }))
    expect(await within(card).findByText('Cap: $0.9512 of $1.00 used')).toBeTruthy()
    const bar = within(card).getByRole('progressbar', { name: 'Cost cap used' })
    expect(bar.getAttribute('aria-valuenow')).toBe('95')
    expect(bar.className).toContain('cap-high')
    expect(card.textContent).toContain('Queries1')
    expect(card.textContent).toContain('Tokens110')
    expect(card.textContent).toContain('Est. cost$0.0012')
    expect(loadUsage).toHaveBeenCalledTimes(2)
  })

  it('says when the cap cannot be loaded', async () => {
    openTutor({ loadUsage: vi.fn().mockRejectedValue(new Error('down')) })
    expect(await screen.findByText('Cost cap unavailable.')).toBeTruthy()
  })

  it('SessionCost counts queries, tokens and cost from real replies', () => {
    const done = (id: number, r: TutorResponse): Entry => ({ id, question: 'q', state: 'done', response: r })
    const entries: Entry[] = [
      done(1, answered),
      done(2, { ...answered, status: 'ABSTAINED', usage: { inputTokens: 50, outputTokens: 5, costUsd: 0.0008 } }),
      done(3, refused),
      { id: 4, question: 'q', state: 'error', message: 'x' },
    ]
    render(<SessionCost entries={entries} usage={usage} />)
    const text = screen.getByRole('region', { name: 'Session cost' }).textContent
    expect(text).toContain('Queries4')
    expect(text).toContain('Tokens165')
    expect(text).toContain('Est. cost$0.0020')
  })
})

describe('fetchUsage', () => {
  it('reads the demo student usage', async () => {
    const body = { studentId: 3, usedUsd: 0.1, capUsd: 1, remainingUsd: 0.9 }
    const fetchImpl = vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status: 200 }))
    expect(await fetchUsage('demo', fetchImpl)).toEqual(body)
    expect(fetchImpl).toHaveBeenCalledWith('/api/students/demo/usage')
  })

  it('rejects on an error status', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(new Response('{}', { status: 404 }))
    await expect(fetchUsage(7, fetchImpl)).rejects.toThrow('404')
  })
})

describe('fetchSources', () => {
  it('reads GET /api/sources', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(new Response(JSON.stringify(sources), { status: 200 }))
    expect(await fetchSources(fetchImpl)).toEqual(sources)
    expect(fetchImpl).toHaveBeenCalledWith('/api/sources')
  })

  it('rejects with the status on an error, and with a plain message when the backend is down', async () => {
    await expect(fetchSources(vi.fn().mockResolvedValue(new Response('{}', { status: 500 })))).rejects.toMatchObject({
      status: 500,
    })
    await expect(fetchSources(vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))).rejects.toMatchObject({
      status: 0,
      message: expect.stringContaining("Couldn't reach the backend"),
    })
  })
})

describe('askTutor', () => {
  const respond = (status: number, body: unknown = {}) =>
    vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status }))

  it('posts the question and returns the response', async () => {
    const fetchImpl = respond(200, refused)
    expect(await askTutor('q', undefined, fetchImpl)).toEqual(refused)
    expect(fetchImpl).toHaveBeenCalledWith('/api/tutor/ask', expect.objectContaining({ method: 'POST', body: '{"question":"q"}' }))
  })

  it.each([
    [404, 'not-found'],
    [503, 'unavailable'],
    [500, 'server'],
  ])('maps HTTP %i to %s', async (status, kind) => {
    await expect(askTutor('q', undefined, respond(status))).rejects.toMatchObject({ kind })
  })

  it('maps a network failure to network', async () => {
    const fetchImpl = vi.fn().mockRejectedValue(new TypeError('Failed to fetch'))
    await expect(askTutor('q', undefined, fetchImpl)).rejects.toMatchObject({ kind: 'network' })
  })
})
