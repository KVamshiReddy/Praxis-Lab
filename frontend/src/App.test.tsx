import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import App, { SessionBar, type Entry } from './App'
import { askTutor, fetchUsage, TutorError, type StudentUsage, type TutorResponse } from './api'

const refused: TutorResponse = {
  status: 'REFUSED',
  reason: 'INVESTMENT_ADVICE',
  answer: "I can't give investment advice.",
  citations: [],
  usage: { inputTokens: 0, outputTokens: 0, costUsd: 0 },
}

describe('App', () => {
  it('shows the banner and disables Ask when the box is empty', () => {
    render(<App ask={vi.fn()} />)
    expect(screen.getByRole('note').textContent).toContain('Not investment advice.')
    expect((screen.getByRole('button', { name: 'Ask' }) as HTMLButtonElement).disabled).toBe(true)
  })

  it('disables Ask while loading, then shows the answer', async () => {
    let resolve!: (r: TutorResponse) => void
    const ask = vi.fn(() => new Promise<TutorResponse>((r) => (resolve = r)))
    render(<App ask={ask} />)
    await userEvent.type(screen.getByLabelText('Question'), 'Should I buy Apple stock?')
    await userEvent.click(screen.getByRole('button', { name: 'Ask' }))
    expect(screen.getByText('Looking in the approved sources…')).toBeTruthy()
    expect((screen.getByRole('button', { name: 'Asking…' }) as HTMLButtonElement).disabled).toBe(true)
    resolve(refused)
    expect(await screen.findByText('The question asks for investment advice.')).toBeTruthy()
  })

  it('shows an error with a retry that asks again', async () => {
    const ask = vi
      .fn()
      .mockRejectedValueOnce(new TutorError('unavailable', 'The tutor model is unavailable right now.', 503))
      .mockResolvedValueOnce(refused)
    render(<App ask={ask} />)
    await userEvent.click(screen.getByRole('button', { name: 'Should I buy Apple stock?' }))
    expect((await screen.findByRole('alert')).textContent).toContain('unavailable')
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByText('The question asks for investment advice.')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(ask).toHaveBeenCalledTimes(2)
  })
})

describe('App layout and session bar', () => {
  const usage: StudentUsage = { studentId: 1, usedUsd: 0.25, capUsd: 1, remainingUsd: 0.75 }
  const answered: TutorResponse = {
    status: 'ANSWERED',
    reason: null,
    answer: 'Apple depends on suppliers [1].',
    citations: [],
    usage: { inputTokens: 100, outputTokens: 10, costUsd: 0.0012 },
  }

  it('has the Praxis Lab header and a menu with Tutor active and the rest coming soon', () => {
    render(<App ask={vi.fn()} loadUsage={vi.fn().mockResolvedValue(usage)} />)
    expect(screen.getByText('Praxis Lab')).toBeTruthy()
    const nav = screen.getByRole('navigation', { name: 'Main' })
    expect(nav.querySelector('[aria-current="page"]')?.textContent).toBe('Tutor')
    for (const name of [/Agent Lab/, /Results/]) {
      const item = screen.getByRole('button', { name }) as HTMLButtonElement
      expect(item.disabled).toBe(true)
      expect(item.textContent).toContain('coming soon')
    }
  })

  it('shows a loading skeleton and announces answers politely', async () => {
    let resolve!: (r: TutorResponse) => void
    render(<App ask={() => new Promise((r) => (resolve = r))} loadUsage={vi.fn().mockResolvedValue(usage)} />)
    expect(screen.getByRole('list', { name: 'Questions and answers' }).getAttribute('aria-live')).toBe('polite')
    await userEvent.click(screen.getByRole('button', { name: 'Should I buy Apple stock?' }))
    expect(document.querySelectorAll('.skeleton .sk-line')).toHaveLength(3)
    resolve(refused)
    expect(await screen.findByText('Refused')).toBeTruthy()
    expect(document.querySelector('.skeleton')).toBeNull()
  })

  it('counts the session and shows the cap used, refreshing it after each answer', async () => {
    const loadUsage = vi
      .fn()
      .mockResolvedValueOnce(usage)
      .mockResolvedValueOnce({ ...usage, usedUsd: 0.9512 })
    render(<App ask={vi.fn().mockResolvedValue(answered)} loadUsage={loadUsage} />)
    expect(await screen.findByText('Cap: $0.2500 of $1.00 used')).toBeTruthy()
    expect(screen.getByRole('progressbar', { name: 'Cost cap used' }).getAttribute('aria-valuenow')).toBe('25')

    await userEvent.click(screen.getByRole('button', { name: "What was Apple's total net sales in fiscal 2026?" }))
    expect(await screen.findByText('Cap: $0.9512 of $1.00 used')).toBeTruthy()
    const bar = screen.getByRole('progressbar', { name: 'Cost cap used' })
    expect(bar.getAttribute('aria-valuenow')).toBe('95')
    expect(bar.className).toContain('cap-high')
    expect(loadUsage).toHaveBeenCalledTimes(2)
  })

  it('says when the cap cannot be loaded', async () => {
    render(<App ask={vi.fn()} loadUsage={vi.fn().mockRejectedValue(new Error('down'))} />)
    expect(await screen.findByText('Cost cap unavailable.')).toBeTruthy()
  })

  it('SessionBar counts asked, answered, not answered, refused and cost', () => {
    const done = (id: number, r: TutorResponse): Entry => ({ id, question: 'q', state: 'done', response: r })
    const entries: Entry[] = [
      done(1, answered),
      done(2, { ...answered, status: 'ABSTAINED', usage: { inputTokens: 0, outputTokens: 0, costUsd: 0.0008 } }),
      done(3, refused),
      { id: 4, question: 'q', state: 'error', message: 'x' },
    ]
    render(<SessionBar entries={entries} usage={usage} />)
    const text = screen.getByRole('region', { name: 'This session' }).textContent
    expect(text).toContain('Asked4')
    expect(text).toContain('Answered1')
    expect(text).toContain('Not answered1')
    expect(text).toContain('Refused1')
    expect(text).toContain('Session cost$0.0020')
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
