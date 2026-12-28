import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { renderAt } from '../../test-utils'
import { AgentLabPage } from './AgentLabPage'
import { ProfessorViewPage } from './ProfessorViewPage'

const NOTICE = 'Preview. This screen is not built yet. The data below is sample data.'

describe('Agent Lab preview', () => {
  it('starts with the preview notice and labels sample data', () => {
    renderAt(<AgentLabPage />)
    expect(screen.getByRole('note').textContent).toContain(NOTICE)
    expect(screen.getAllByText('Sample data').length).toBeGreaterThanOrEqual(3)
  })

  it('has the six step progress bar with one current step', () => {
    renderAt(<AgentLabPage />)
    const steps = within(screen.getByRole('list', { name: 'Agent Lab steps' })).getAllByRole('listitem')
    expect(steps.map((s) => s.textContent?.replace(/\(done\)/, '').replace(/^\d/, ''))).toEqual([
      'Define',
      'Sources',
      'Build',
      'Your tests',
      'Run and report',
      'Reflect',
    ])
    expect(steps.filter((s) => s.getAttribute('aria-current') === 'step')).toHaveLength(1)
  })

  it('has a build form with a job, instructions with a counter, and company chips', async () => {
    renderAt(<AgentLabPage />)
    expect(screen.getByLabelText('Job')).toBeTruthy()
    const instructions = screen.getByLabelText('Instructions') as HTMLTextAreaElement
    await userEvent.clear(instructions)
    await userEvent.type(instructions, 'Cite every figure.')
    expect(screen.getByText('18 / 1,200')).toBeTruthy()
    const walmart = screen.getByRole('button', { name: 'Walmart' })
    expect(walmart.getAttribute('aria-pressed')).toBe('false')
    await userEvent.click(walmart)
    expect(walmart.getAttribute('aria-pressed')).toBe('true')
  })

  it('has two score cards and a failure table', () => {
    renderAt(<AgentLabPage />)
    expect(screen.getByRole('heading', { name: 'Your own tests' })).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'Questions you did not see' })).toBeTruthy()
    const table = screen.getByRole('table', { name: /Failures/ })
    expect(within(table).getAllByRole('columnheader').map((h) => h.textContent)).toEqual([
      'Question',
      'What went wrong',
      'Tag',
    ])
  })
})

describe('Professor View preview', () => {
  it('starts with the preview notice and labels every block as sample data', () => {
    renderAt(<ProfessorViewPage />)
    expect(screen.getByRole('note').textContent).toContain(NOTICE)
    expect(screen.getAllByText('Sample data')).toHaveLength(4)
  })

  it('has stat cards, flags, the worksheet table and the reflection', () => {
    renderAt(<ProfessorViewPage />)
    expect(within(screen.getByRole('region', { name: 'Class summary' })).getAllByRole('listitem')).toHaveLength(4)
    expect(screen.getByRole('heading', { name: 'Flags to look at' })).toBeTruthy()
    const table = screen.getByRole('table', { name: /worksheet/ })
    expect(within(table).getAllByRole('columnheader').map((h) => h.textContent)).toEqual([
      'Item',
      'Student value',
      'Source value',
      'Check',
      'Source opened',
    ])
    expect(within(table).getByText('Mistake found').className).toBe('badge badge-mistake_found')
    expect(screen.getByRole('heading', { name: 'Reflection' })).toBeTruthy()
  })
})
