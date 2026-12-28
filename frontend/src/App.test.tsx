import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import App from './App'
import { askTutor, TutorError, type TutorResponse } from './api'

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
    expect(await screen.findByText('Refused: Investment advice')).toBeTruthy()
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
    expect(await screen.findByText('Refused: Investment advice')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(ask).toHaveBeenCalledTimes(2)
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
