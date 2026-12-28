import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { renderAt } from '../../test-utils'
import { HomePage } from './HomePage'

const show = () => renderAt(<HomePage />)

describe('Course Home', () => {
  it('has the hero copy exactly, and the two buttons', () => {
    show()
    expect(screen.getByText('PRAXIS LAB · COURSE WORKSPACE')).toBeTruthy()
    expect(
      screen.getByRole('heading', { level: 1, name: 'Learn how AI is really used in your field, by doing real work.' }),
    ).toBeTruthy()
    expect(
      screen.getByText(
        'Praxis Lab plugs into your course and works alongside the learning system your school already uses. Students ask a tutor that must show its source, do real tasks with AI and check every result, and build their own assistant. Professors get a clear, gradable record.',
      ),
    ).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Try Source Tutor' }).getAttribute('href')).toBe('/tutor')
    expect(screen.getByRole('link', { name: 'Explore Real Tasks' }).getAttribute('href')).toBe('/tasks')
  })

  it('has the three step cards with label, title, text and two facts', () => {
    show()
    const steps = within(screen.getByRole('region', { name: 'How Praxis Lab works' })).getAllByRole('listitem')
    expect(steps.map((s) => s.querySelector('.label')?.textContent)).toEqual(['01 · ASK', '02 · DO', '03 · BUILD'])
    expect(steps.map((s) => within(s).getByRole('heading').textContent)).toEqual([
      'Ask a source-locked tutor',
      'Do real tasks, check results',
      'Build, test and reflect',
    ])
    expect(steps[0].textContent).toContain('If the sources do not say, the tutor replies "not in the sources".')
    expect(steps.map((s) => s.querySelector('.step-facts')?.textContent)).toEqual([
      'Real sourcesAlways cited',
      'Real workSide-by-side check',
      'Professor recordGradable log',
    ])
  })

  it('the demo box links each company chip to the tutor with a starter question', () => {
    show()
    const demo = screen.getByRole('region', { name: 'TRY THE DEMO' })
    expect(demo.textContent).toContain('Demo course: Equities research. Real SEC filings from five public companies.')
    expect(demo.textContent).toContain('Demo example')
    const chips = within(demo).getAllByRole('link')
    expect(chips.map((c) => c.textContent)).toEqual(['AAPLApple', 'MSFTMicrosoft', 'JPMJPMorgan', 'WMTWalmart', 'PGP&G'])
    const q = (a: HTMLElement) => new URL(a.getAttribute('href')!, 'http://x').searchParams.get('q')
    expect(chips.map((c) => new URL(c.getAttribute('href')!, 'http://x').pathname)).toEqual(Array(5).fill('/tutor'))
    expect(chips.map(q)).toEqual([
      "What were Apple's total net sales in fiscal 2026?",
      "What was Microsoft's total revenue in fiscal 2026?",
      "What was JPMorgan's net income in 2025?",
      "What are Walmart's main risk factors?",
      "What are P&G's reportable segments?",
    ])
  })

  it('keeps equities, finance, SEC and stocks out of the hero and the steps', () => {
    show()
    const hero = screen.getByRole('region', { name: 'Learn how AI is really used in your field, by doing real work.' })
    const steps = screen.getByRole('region', { name: 'How Praxis Lab works' })
    for (const el of [hero, steps]) {
      expect(el.textContent).not.toMatch(/equit|financ|\bSEC\b|stock/i)
    }
  })

  it('has no pricing, testimonials or stats', () => {
    show()
    expect(document.body.textContent).not.toMatch(/pric|testimonial|\$|%|\busers\b/i)
  })

  it('the hero diagram is decorative', () => {
    const { container } = show()
    expect(container.querySelector('.hero-diagram')?.getAttribute('aria-hidden')).toBe('true')
  })
})
