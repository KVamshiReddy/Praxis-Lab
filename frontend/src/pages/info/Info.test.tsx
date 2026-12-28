import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Source } from '../../api'
import { ApiError } from '../../api'
import { renderAt } from '../../test-utils'
import { fiscalPeriod } from './fiscalPeriod'
import { HowItWorksPage } from './HowItWorksPage'
import { SourcesPage } from './SourcesPage'

const source = (over: Partial<Source>): Source => ({
  id: 1,
  registryNo: 1,
  companyOrPublisher: 'Apple Inc.',
  title: 'Annual Report',
  docType: '10-K',
  period: 'FY ended 2026-09-26, filed 2026-11-03',
  url: 'https://www.sec.gov/example',
  dateAdded: '2026-12-20',
  seeded: false,
  ...over,
})

describe('Sources', () => {
  it('shows the registry as a table with the five columns and the curation note', async () => {
    const load = vi.fn().mockResolvedValue([
      source({}),
      source({ id: 2, companyOrPublisher: 'Investor.gov', title: 'How to Read a 10-K', docType: 'guide', period: 'Accessed 2026-12-20', url: null, seeded: true }),
    ])
    renderAt(<SourcesPage loadSources={load} />)
    expect(screen.getByText('Sources are curated by the builder and not expert approved.')).toBeTruthy()
    const table = await screen.findByRole('table')
    expect(within(table).getAllByRole('columnheader').map((h) => h.textContent)).toEqual([
      'Company',
      'Document',
      'Fiscal year',
      'Form',
      'Added',
    ])
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows.map((r) => within(r).getAllByRole('cell').map((c) => c.textContent))).toEqual([
      ['Apple Inc.', 'Annual Report (opens in a new tab)', 'FY ended 2026-09-26', '10-K', '2026-12-20'],
      ['Investor.govDemo data', 'How to Read a 10-K', 'Accessed 2026-12-20', 'guide', '2026-12-20'],
    ])
    expect(within(rows[0]).getByRole('link').getAttribute('href')).toBe('https://www.sec.gov/example')
  })

  it('shows an empty state when there are no sources', async () => {
    renderAt(<SourcesPage loadSources={vi.fn().mockResolvedValue([])} />)
    expect(await screen.findByText('No sources are loaded yet.')).toBeTruthy()
  })

  it('shows an error with a retry', async () => {
    const load = vi.fn().mockRejectedValueOnce(new ApiError(0, "Couldn't reach the backend.")).mockResolvedValue([source({})])
    renderAt(<SourcesPage loadSources={load} />)
    expect((await screen.findByRole('alert')).textContent).toContain("Couldn't reach")
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
    await waitFor(() => expect(screen.getByRole('table')).toBeTruthy())
  })

  it('fiscalPeriod drops the filing date', () => {
    expect(fiscalPeriod('FY ended 2026-09-26, filed 2026-11-03')).toBe('FY ended 2026-09-26')
    expect(fiscalPeriod('Accessed 2026-12-20')).toBe('Accessed 2026-12-20')
    expect(fiscalPeriod(null)).toBe('Not given')
  })
})

describe('How it works', () => {
  it('has the four blocks and no scores or figures', () => {
    renderAt(<HowItWorksPage />)
    expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual([
      'Cite or abstain',
      'No investment advice',
      'A spending cap for every student',
      'Honest scores',
    ])
    const text = screen.getAllByRole('listitem').map((li) => li.querySelector('p')?.textContent ?? '').join(' ')
    expect(text).not.toMatch(/\d/)
  })
})
