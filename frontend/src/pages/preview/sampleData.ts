// Static sample data for the preview pages (Agent Lab, Professor View). Not real results: every place
// that shows it is labeled "Sample data". The real screens are not built yet.

export const AGENT_STEPS = ['Define', 'Sources', 'Build', 'Your tests', 'Run and report', 'Reflect']
export const AGENT_CURRENT_STEP = 4

export const AGENT_COMPANIES = ['Apple', 'Microsoft', 'JPMorgan', 'Walmart', 'P&G']

export const AGENT_SAMPLE = {
  job: 'Equity research analyst',
  instructions:
    'Answer questions about the latest annual report. Quote the exact figure and cite the section. If the report does not say, reply "not in the sources".',
  companies: ['Apple', 'Microsoft'],
  ownTests: { passed: 9, total: 10 },
  unseen: { passed: 6, total: 10 },
}

export const AGENT_FAILURES = [
  { question: 'Operating income, fiscal 2026', wrong: 'Used the prior year column', tag: 'Wrong period' },
  { question: 'Segment revenue growth', wrong: 'Gave a percent with no calculation shown', tag: 'No working' },
  { question: 'Main risk factors', wrong: 'Cited a passage from the quarterly report', tag: 'Wrong source' },
  { question: 'Revenue guidance for next year', wrong: 'Answered instead of saying not in the sources', tag: 'Should abstain' },
]

export const PROFESSOR_STATS = [
  { label: 'Tasks submitted', value: '18 of 24' },
  { label: 'Sources opened per task', value: '5.2' },
  { label: 'Verified without opening the source', value: '3 rows' },
  { label: 'Mistakes found by students', value: '7' },
]

export const PROFESSOR_FLAGS = [
  'Student A marked a number Verified without opening the source (Operating income).',
  'Student C wrote a value that does not match the source (Gross margin).',
  'Student F submitted with no reflection.',
]

// Made-up round values for a made-up company, so nobody reads them as figures from a real filing.
export const PROFESSOR_WORKSHEET = [
  { check: 'Total revenue', student: '$1,200 million', source: '$1,200 million', status: 'VERIFIED', opened: true },
  { check: 'Operating income', student: '$300 million', source: '$300 million', status: 'VERIFIED', opened: false },
  { check: 'Net income', student: '$240 million', source: '$240 million', status: 'NOT_VERIFIED', opened: false },
  { check: 'Gross margin', student: '45%', source: '42%', status: 'MISTAKE_FOUND', opened: true },
] as const

export const PROFESSOR_REFLECTION = {
  aiHelped: 'The tutor found the income statement fast. It did not explain why the gross margin differed.',
  checked: 'I opened the income statement for each number. The margin the AI gave was rounded the wrong way.',
  nextTime: 'Open the source first, then ask the tutor.',
}
