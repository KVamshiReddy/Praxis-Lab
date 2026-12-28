import { describe, expect, it } from 'vitest'

// Raw source of the stylesheets and UI files, read at test time.
const tokensCss = Object.values(import.meta.glob('./tokens.css', { query: '?raw', import: 'default', eager: true }))[0] as string
const stylesheets = import.meta.glob(['../**/*.css', '!./tokens.css'], { query: '?raw', import: 'default', eager: true }) as Record<string, string>
const uiFiles = import.meta.glob(['../**/*.tsx', '../**/*.ts', '!../**/*.test.ts', '!../**/*.test.tsx'], {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>

function token(name: string): string {
  const m = tokensCss.match(new RegExp(`--${name}:\\s*(#[0-9a-fA-F]{6})`))
  if (!m) throw new Error(`no hex token --${name}`)
  return m[1]
}

// WCAG 2 relative luminance and contrast ratio.
function luminance(hex: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
  const lin = (c: number) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
}

function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  return (hi + 0.05) / (lo + 0.05)
}

describe('design tokens', () => {
  it('has the eight Quiet Terminal colors', () => {
    expect([
      token('ground'),
      token('surface'),
      token('elevated'),
      token('ink'),
      token('muted'),
      token('rule'),
      token('accent'),
      token('accent-ink'),
    ].map((c) => c.toUpperCase())).toEqual(['#141619', '#1C1F24', '#252930', '#ECEEF2', '#949BA6', '#2E333B', '#D99B26', '#141619'])
  })

  it.each([
    ['ink', 'ground'],
    ['ink', 'surface'],
    ['ink', 'elevated'],
    ['muted', 'ground'],
    ['muted', 'surface'],
    ['muted', 'elevated'],
    ['accent', 'ground'],
    ['accent', 'surface'],
    ['accent', 'elevated'],
    ['accent-ink', 'accent'],
    ['ok', 'surface'],
    ['warn', 'surface'],
    ['bad', 'surface'],
    ['ok', 'elevated'],
    ['warn', 'elevated'],
    ['bad', 'elevated'],
  ])('text --%s on --%s has contrast of at least 4.5:1', (fg, bg) => {
    expect(contrast(token(fg), token(bg))).toBeGreaterThanOrEqual(4.5)
  })

  it('no stylesheet uses a color that is not a token', () => {
    const files = Object.entries(stylesheets)
    expect(files.length).toBeGreaterThan(3)
    for (const [file, css] of files) {
      const colors = css.match(/#[0-9a-fA-F]{3,8}\b|rgba?\(/g) ?? []
      expect({ file, colors }).toEqual({ file, colors: [] })
    }
  })
})

describe('UI copy', () => {
  it('has no em dashes in any UI file', () => {
    const files = Object.entries(uiFiles)
    expect(files.length).toBeGreaterThan(10)
    for (const [file, text] of files) {
      expect({ file, hasEmDash: text.includes('\u2014') }).toEqual({ file, hasEmDash: false })
    }
  })

  it('does not name AWS, Amazon or Stevens', () => {
    for (const [file, text] of Object.entries(uiFiles)) {
      expect({ file, match: text.match(/\b(AWS|Amazon|Stevens)\b/) }).toEqual({ file, match: null })
    }
  })
})
