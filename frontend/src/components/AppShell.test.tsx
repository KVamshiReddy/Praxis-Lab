import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import App from '../App'
import type { TaskApi } from '../api'
import { BANNER_TEXT } from './Banner'
import { Logo } from './Logo'

const ROUTES: [string, string][] = [
  ['/', 'Praxis Lab'],
  ['/tutor', 'Source Tutor · Praxis Lab'],
  ['/tasks', 'Job Tasks · Praxis Lab'],
  ['/agent-lab', 'Agent Lab · Praxis Lab'],
  ['/results', 'Professor View · Praxis Lab'],
  ['/sources', 'Sources · Praxis Lab'],
  ['/how-it-works', 'How it works · Praxis Lab'],
  ['/no-such-page', 'Page not found · Praxis Lab'],
]

const never = () => new Promise<never>(() => undefined)

function openAt(path: string) {
  window.history.replaceState(null, '', path)
  const taskApi = { listTasks: vi.fn(never), getAttempt: vi.fn(never) } as unknown as TaskApi
  return render(<App ask={vi.fn()} loadUsage={vi.fn(never)} loadSources={vi.fn(never)} taskApi={taskApi} />)
}

describe('AppShell', () => {
  it.each(ROUTES)('%s shows the banner first and sets the page title', (path, title) => {
    const { container } = openAt(path)
    const banner = screen.getByText(BANNER_TEXT)
    expect(banner.getAttribute('role')).toBe('note')
    // The banner is the first thing on the page after the skip link.
    expect(container.querySelector('.shell > .banner')).toBe(banner)
    expect(document.title).toBe(title)
  })

  it('has the five menu items, in order, with Preview tags on Agent Lab and Professor View', () => {
    openAt('/')
    const nav = screen.getByRole('navigation', { name: 'Main' })
    const links = within(nav).getAllByRole('link')
    expect(links.map((a) => a.textContent)).toEqual([
      'Course Home',
      'Source Tutor',
      'Job Tasks',
      'Agent LabPreview',
      'Professor ViewPreview',
    ])
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['/', '/tutor', '/tasks', '/agent-lab', '/results'])
    // Every menu icon is decorative.
    for (const svg of nav.querySelectorAll('svg')) expect(svg.getAttribute('aria-hidden')).toBe('true')
  })

  it('marks only the current menu item active', async () => {
    openAt('/')
    const nav = screen.getByRole('navigation', { name: 'Main' })
    expect(nav.querySelector('[aria-current="page"]')?.textContent).toBe('Course Home')
    await userEvent.click(within(nav).getByRole('link', { name: /Agent Lab/ }))
    expect(nav.querySelectorAll('[aria-current="page"]')).toHaveLength(1)
    expect(nav.querySelector('[aria-current="page"]')?.textContent).toBe('Agent LabPreview')
    expect(window.location.pathname).toBe('/agent-lab')
  })

  it('has the wordmark, the course line, the LMS note and links to Sources and How it works', () => {
    openAt('/')
    const rail = screen.getByRole('complementary', { name: 'Side menu' })
    expect(within(rail).getByText('Course AI Lab')).toBeTruthy()
    expect(within(rail).getByText('Works with your existing LMS')).toBeTruthy()
    expect(within(rail).getByRole('link', { name: 'Sources' }).getAttribute('href')).toBe('/sources')
    expect(within(rail).getByRole('link', { name: 'How it works' }).getAttribute('href')).toBe('/how-it-works')
    expect(screen.getAllByText('Praxis Lab').length).toBeGreaterThan(0)
    // The menu and footer sell Praxis Lab in general, not the equities demo.
    expect(rail.textContent).not.toMatch(/equit|financ|\bSEC\b|stock/i)
  })

  // jsdom applies no media queries, so the top bar (shown below 900px) counts as hidden here.
  it('the menu button opens and closes the drawer, and Escape closes it', async () => {
    const { container } = openAt('/')
    const button = screen.getByRole('button', { name: 'Open menu', hidden: true })
    expect(button.getAttribute('aria-expanded')).toBe('false')
    await userEvent.click(button)
    expect(container.querySelector('.shell-open')).toBeTruthy()
    const close = screen.getAllByRole('button', { name: 'Close menu', hidden: true })[0]
    expect(close.getAttribute('aria-expanded')).toBe('true')
    await userEvent.keyboard('{Escape}')
    expect(container.querySelector('.shell-open')).toBeNull()
    await userEvent.click(screen.getByRole('button', { name: 'Open menu', hidden: true }))
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', { name: 'Job Tasks' }))
    expect(container.querySelector('.shell-open')).toBeNull()
  })

  it('shows a 404 page with a way home for an unknown address', async () => {
    openAt('/does-not-exist')
    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeTruthy()
    await userEvent.click(screen.getByRole('link', { name: 'Go to Course Home' }))
    expect(window.location.pathname).toBe('/')
  })

  it('has a skip link to the main content', () => {
    openAt('/')
    expect(screen.getByRole('link', { name: 'Skip to content' }).getAttribute('href')).toBe('#main')
    expect(document.getElementById('main')?.tagName).toBe('MAIN')
  })
})

describe('Logo', () => {
  it.each([
    ['onDark', 'var(--ink)', 'var(--accent)'],
    ['color', 'currentColor', 'var(--accent)'],
    ['mono', 'currentColor', 'currentColor'],
  ] as const)('%s: jaws %s, square %s, decorative, sized', (variant, jaws, square) => {
    const { container } = render(<Logo variant={variant} size={40} />)
    const svg = container.querySelector('svg')!
    expect(svg.getAttribute('aria-hidden')).toBe('true')
    expect(svg.getAttribute('width')).toBe('40')
    expect([...svg.querySelectorAll('path')].map((p) => p.getAttribute('fill'))).toEqual([jaws, jaws])
    expect(svg.querySelector('rect')?.getAttribute('fill')).toBe(square)
  })
})
