import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi, type Mocked } from 'vitest'
import App from '../App'
import { ApiError, taskApi, type Attempt, type TaskApi, type TaskDetail, type TutorResponse } from '../api'
import { renderAt } from '../test-utils'
import { TaskPage as TaskPageView } from './TaskPage'
import { TasksPage as TasksPageView } from './TasksPage'

// The pages use router links, so they render inside a router.
const TasksPage = (props: Parameters<typeof TasksPageView>[0]) => renderAt(<TasksPageView {...props} />, '/tasks')
const TaskPage = (props: Parameters<typeof TaskPageView>[0]) => renderAt(<TaskPageView {...props} />, '/tasks/T1')

const task: TaskDetail = {
  id: 'T1',
  title: 'Microsoft fact sheet',
  brief: 'Hi, I need a one-page fact sheet on Microsoft.',
  companies: ['Microsoft'],
  checks: [
    { id: 'T1-C1', label: 'Total revenue, fiscal 2026' },
    { id: 'T1-C2', label: 'Total revenue, fiscal 2025' },
  ],
}

const answered: TutorResponse = {
  status: 'ANSWERED',
  reason: null,
  answer: "Microsoft's total revenue was $331,839 million in fiscal 2026 [1].",
  citations: [
    {
      n: 1,
      chunkId: 17127,
      registryNo: 3,
      title: 'Microsoft 10-K',
      section: 'Item 8 Financial Statements',
      contextHeader: 'Microsoft Corporation | 10-K | FY ended 2026-06-30 | Item 8 Financial Statements | in millions',
      snippet: 'Total revenue | 2026 | 331,839',
      text: 'Table: INCOME STATEMENTS\nTotal revenue | 2026 | 331,839',
    },
  ],
  usage: { inputTokens: 1000, outputTokens: 20, costUsd: 0.000163 },
}

function attempt(over: Partial<Attempt> = {}): Attempt {
  return {
    id: 11,
    taskId: 'T1',
    studentId: 1,
    status: 'DRAFT',
    answer: '',
    reflections: { aiHelped: '', checked: '', nextTime: '' },
    checks: [],
    questions: [],
    createdAt: '2026-12-27T10:00:00Z',
    updatedAt: '2026-12-27T10:00:00Z',
    submittedAt: null,
    ...over,
  }
}

function fakeApi(over: Partial<TaskApi> = {}): Mocked<TaskApi> {
  return {
    listTasks: vi.fn().mockResolvedValue([
      { id: 'T1', title: 'Microsoft fact sheet', companies: ['Microsoft'], teaser: 'Hi, I need a fact sheet.', checks: 9 },
      { id: 'T2', title: 'Compare Apple and Microsoft profitability', companies: ['Apple', 'Microsoft'], teaser: 'The team wants a comparison.', checks: 10 },
    ]),
    getTask: vi.fn().mockResolvedValue(task),
    startAttempt: vi.fn().mockResolvedValue(attempt()),
    getAttempt: vi.fn().mockResolvedValue(attempt()),
    saveAttempt: vi.fn().mockImplementation(async (_id: number, body: Partial<Attempt>) => attempt(body)),
    citationOpened: vi.fn().mockResolvedValue(undefined),
    submitAttempt: vi.fn().mockResolvedValue({
      attemptId: 11,
      status: 'SUBMITTED',
      submittedAt: '2026-12-27T11:00:00Z',
      questionsAsked: 2,
      citationsOpened: 1,
      checks: 1,
      verified: 1,
      notVerified: 0,
      mistakesFound: 0,
      reflectionsFilled: 1,
      answerWords: 6,
    }),
    ask: vi.fn().mockResolvedValue(answered),
    ...over,
  } as unknown as Mocked<TaskApi>
}

beforeEach(() => window.localStorage.clear())

describe('Job Tasks menu and list', () => {
  it('the Job Tasks menu item opens the task list and is marked current', async () => {
    const api = fakeApi()
    window.history.replaceState(null, '', '/tutor')
    render(
      <App
        ask={vi.fn()}
        loadUsage={vi.fn().mockResolvedValue({ studentId: 1, usedUsd: 0, capUsd: 1, remainingUsd: 1 })}
        loadSources={vi.fn().mockResolvedValue([])}
        taskApi={api}
      />,
    )
    const link = screen.getByRole('link', { name: 'Job Tasks' })
    expect(link.getAttribute('href')).toBe('/tasks')
    await userEvent.click(link)
    expect(await screen.findByRole('heading', { name: 'Job Tasks', level: 1 })).toBeTruthy()
    expect(window.location.pathname).toBe('/tasks')
    expect(screen.getByRole('link', { name: 'Job Tasks' }).getAttribute('aria-current')).toBe('page')
    expect(screen.getByRole('link', { name: 'Source Tutor' }).getAttribute('aria-current')).toBeNull()
    expect(document.title).toBe('Job Tasks · Praxis Lab')
  })

  it('shows one card per task with a link to the task', async () => {
    TasksPage({ api: fakeApi() })
    const list = await screen.findByRole('list', { name: 'Tasks' })
    const cards = within(list).getAllByRole('listitem')
    expect(cards).toHaveLength(2)
    expect(within(cards[1]).getByText('Apple · Microsoft')).toBeTruthy()
    expect(within(cards[1]).getByText('10 checks')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Open task T1: Microsoft fact sheet' }).getAttribute('href')).toBe('/tasks/T1')
  })

  it('shows each task as Not started, In progress or Submitted from the saved attempt', async () => {
    window.localStorage.setItem('praxis.taskAttempt.T1', '11')
    window.localStorage.setItem('praxis.taskAttempt.T2', '12')
    const api = fakeApi({
      listTasks: vi.fn().mockResolvedValue([
        { id: 'T1', title: 'One', companies: ['Apple'], teaser: 't', checks: 1 },
        { id: 'T2', title: 'Two', companies: ['Apple'], teaser: 't', checks: 1 },
        { id: 'T3', title: 'Three', companies: ['Apple'], teaser: 't', checks: 1 },
      ]),
      getAttempt: vi.fn().mockImplementation(async (id: number) => attempt({ id, status: id === 12 ? 'SUBMITTED' : 'DRAFT' })),
    })
    TasksPage({ api })
    const list = await screen.findByRole('list', { name: 'Tasks' })
    const cards = within(list).getAllByRole('listitem')
    expect(await within(cards[0]).findByText('In progress')).toBeTruthy()
    expect(await within(cards[1]).findByText('Submitted')).toBeTruthy()
    expect(await within(cards[2]).findByText('Not started')).toBeTruthy()
  })

  it('shows an error with a retry when the list fails', async () => {
    const api = fakeApi({ listTasks: vi.fn().mockRejectedValueOnce(new ApiError(0, "Couldn't reach the backend.")).mockResolvedValue([]) })
    TasksPage({ api })
    expect((await screen.findByRole('alert')).textContent).toContain("Couldn't reach")
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })
})

describe('TaskPage', () => {
  it('starts an attempt and shows the brief, worksheet and tutor side by side', async () => {
    const api = fakeApi()
    TaskPage({ taskId: 'T1', api })
    expect(await screen.findByRole('heading', { name: 'Microsoft fact sheet' })).toBeTruthy()
    expect(screen.getByLabelText('Brief').textContent).toContain('one-page fact sheet')
    expect(screen.getByRole('region', { name: 'Brief and worksheet' })).toBeTruthy()
    expect(screen.getByRole('region', { name: 'Tutor for this task' })).toBeTruthy()
    expect(api.startAttempt).toHaveBeenCalledWith('T1')
    expect(window.localStorage.getItem('praxis.taskAttempt.T1')).toBe('11')
  })

  it('reopens the attempt saved in this browser, with its questions in the chat', async () => {
    window.localStorage.setItem('praxis.taskAttempt.T1', '11')
    const api = fakeApi({
      getAttempt: vi.fn().mockResolvedValue(
        attempt({
          answer: 'Draft answer',
          questions: [{ id: 5, question: 'What was revenue?', response: answered, askedAt: '2026-12-27T10:01:00Z' }],
        }),
      ),
    })
    TaskPage({ taskId: 'T1', api })
    expect(await screen.findByText('What was revenue?')).toBeTruthy()
    expect((screen.getByLabelText('Your answer for the analyst') as HTMLTextAreaElement).value).toBe('Draft answer')
    expect(api.getAttempt).toHaveBeenCalledWith(11)
    expect(api.startAttempt).not.toHaveBeenCalled()
  })

  it('starts a new attempt when the saved one is gone', async () => {
    window.localStorage.setItem('praxis.taskAttempt.T1', '99')
    const api = fakeApi({ getAttempt: vi.fn().mockRejectedValue(new ApiError(404, 'no task attempt 99')) })
    TaskPage({ taskId: 'T1', api })
    await screen.findByRole('heading', { name: 'Microsoft fact sheet' })
    expect(api.startAttempt).toHaveBeenCalledWith('T1')
    expect(window.localStorage.getItem('praxis.taskAttempt.T1')).toBe('11')
  })

  it('autosaves the answer, check rows and reflections', async () => {
    const api = fakeApi()
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    await user.type(await screen.findByLabelText('Your answer for the analyst'), 'Revenue was $331,839 million.')
    await user.click(screen.getByRole('button', { name: 'Add check' }))
    expect((screen.getByLabelText('Row 1 what you checked') as HTMLSelectElement).value).toBe('T1-C1')
    await user.type(screen.getByLabelText('Row 1 value'), '$331,839 million')
    await user.selectOptions(screen.getByLabelText('Row 1 status'), 'VERIFIED')
    await user.type(screen.getByLabelText('Row 1 note'), 'Income statement')
    await user.type(screen.getByLabelText('Where did the AI help, and where did it fall short?'), 'Found it.')

    await waitFor(() => expect(screen.getByText('Saved')).toBeTruthy(), { timeout: 3000 })
    const body = api.saveAttempt.mock.calls.at(-1)?.[1]
    expect(api.saveAttempt.mock.calls.at(-1)?.[0]).toBe(11)
    expect(body).toEqual({
      answer: 'Revenue was $331,839 million.',
      reflections: { aiHelped: 'Found it.', checked: '', nextTime: '' },
      checks: [
        { checkId: 'T1-C1', label: 'Total revenue, fiscal 2026', value: '$331,839 million', status: 'VERIFIED', note: 'Income statement' },
      ],
    })
    // Debounced: far fewer saves than keystrokes.
    expect(api.saveAttempt.mock.calls.length).toBeLessThan(5)
  })

  it('adds rows for the next unused check, allows "Other" with a label, and removes rows', async () => {
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api: fakeApi() })
    await user.click(await screen.findByRole('button', { name: 'Add check' }))
    await user.click(screen.getByRole('button', { name: 'Add check' }))
    expect((screen.getByLabelText('Row 2 what you checked') as HTMLSelectElement).value).toBe('T1-C2')
    await user.selectOptions(screen.getByLabelText('Row 2 what you checked'), '')
    await user.type(screen.getByLabelText('Row 2 label'), 'Fiscal year end')
    expect((screen.getByLabelText('Row 2 label') as HTMLInputElement).value).toBe('Fiscal year end')
    await user.click(screen.getByRole('button', { name: 'Remove row 1' }))
    expect(screen.queryByLabelText('Row 2 value')).toBeNull()
    expect((screen.getByLabelText('Row 1 label') as HTMLInputElement).value).toBe('Fiscal year end')
  })

  it('Save draft saves now, and the worksheet hint says sources are tracked', async () => {
    const api = fakeApi()
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    await user.click(await screen.findByRole('button', { name: 'Save draft' }))
    expect(api.saveAttempt).toHaveBeenCalledWith(11, { answer: '', checks: [], reflections: { aiHelped: '', checked: '', nextTime: '' } })
    expect(await screen.findByText('Saved')).toBeTruthy()
    expect(
      screen.getByText('Open the source before you mark a number Verified. Your professor can see whether you did.'),
    ).toBeTruthy()
    expect(document.title).toBe('Microsoft fact sheet · Praxis Lab')
  })

  it('limits each reflection to 1,500 characters and shows a counter', async () => {
    TaskPage({ taskId: 'T1', api: fakeApi() })
    const box = (await screen.findByLabelText('What would you do differently next time?')) as HTMLTextAreaElement
    expect(box.maxLength).toBe(1500)
    expect(screen.getAllByText('0 / 1,500')).toHaveLength(3)
  })

  it('asks the tutor for this attempt and logs opened citations only when opening', async () => {
    const api = fakeApi()
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    await user.type(await screen.findByLabelText('Question for the tutor'), 'What was revenue?{Enter}')
    expect(await screen.findByText(/total revenue was \$331,839 million/)).toBeTruthy()
    expect(api.ask).toHaveBeenCalledWith('What was revenue?', 11)

    await user.click(screen.getByRole('button', { name: 'Source 1' }))
    expect(api.citationOpened).toHaveBeenCalledWith(11, 17127)
    await user.click(screen.getByRole('button', { name: 'Source 1' }))
    expect(api.citationOpened).toHaveBeenCalledTimes(1)
  })

  it('submit saves first, then shows a short summary and locks the worksheet and chat', async () => {
    const api = fakeApi()
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    await user.type(await screen.findByLabelText('Your answer for the analyst'), 'Final answer.')
    await user.click(screen.getByRole('button', { name: 'Submit task' }))

    const summary = await screen.findByRole('region', { name: 'Attempt summary' })
    expect(summary.textContent).toContain('2 questions asked; 1 source opened')
    expect(summary.textContent).toContain('1 check: 1 verified, 0 not verified, 0 mistakes found')
    expect(summary.textContent).toContain('reflections: 1 of 3')
    expect(api.saveAttempt).toHaveBeenCalledWith(11, expect.objectContaining({ answer: 'Final answer.' }))
    expect(api.saveAttempt.mock.invocationCallOrder.at(-1)).toBeLessThan(api.submitAttempt.mock.invocationCallOrder[0])
    expect((screen.getByLabelText('Your answer for the analyst') as HTMLTextAreaElement).disabled).toBe(true)
    expect(screen.queryByRole('button', { name: 'Submit task' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Add check' })).toBeNull()
    expect(screen.getByText('This attempt is submitted, so the tutor is closed for it.')).toBeTruthy()
    expect(screen.queryByLabelText('Question for the tutor')).toBeNull()
  })

  it('shows why a save failed', async () => {
    const api = fakeApi({ saveAttempt: vi.fn().mockRejectedValue(new ApiError(400, 'reflection checked is longer than 1,500 characters')) })
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    await user.type(await screen.findByLabelText('Your answer for the analyst'), 'x')
    expect(await screen.findByText(/Not saved: reflection checked is longer/, undefined, { timeout: 3000 })).toBeTruthy()
  })

  it('a submitted attempt opens read-only with its summary and can be started over', async () => {
    window.localStorage.setItem('praxis.taskAttempt.T1', '11')
    const api = fakeApi({ getAttempt: vi.fn().mockResolvedValue(attempt({ status: 'SUBMITTED', answer: 'Done.' })) })
    const user = userEvent.setup()
    TaskPage({ taskId: 'T1', api })
    expect(await screen.findByRole('region', { name: 'Attempt summary' })).toBeTruthy()
    expect((screen.getByLabelText('Your answer for the analyst') as HTMLTextAreaElement).disabled).toBe(true)
    await user.click(screen.getByRole('button', { name: 'Start a new attempt' }))
    await waitFor(() => expect(api.startAttempt).toHaveBeenCalledWith('T1'))
  })
})

describe('taskApi', () => {
  const ok = (body: unknown, status = 200) =>
    new Response(status === 204 ? null : JSON.stringify(body), { status })

  it('calls the task endpoints with the right methods', async () => {
    const fetchImpl = vi.fn().mockImplementation(async (url: string) => (url.endsWith('/events') ? ok(null, 204) : ok({})))
    const api = taskApi(fetchImpl)
    await api.listTasks()
    await api.getTask('T1')
    await api.startAttempt('T1')
    await api.getAttempt(11)
    await api.saveAttempt(11, { answer: 'a', checks: [], reflections: { aiHelped: '', checked: '', nextTime: '' } })
    await expect(api.citationOpened(11, 17127)).resolves.toBeUndefined()
    await api.submitAttempt(11)
    await api.ask('q', 11)
    const calls = fetchImpl.mock.calls.map(([url, init]) => `${init?.method ?? 'GET'} ${url}`)
    expect(calls).toEqual([
      'GET /api/tasks',
      'GET /api/tasks/T1',
      'POST /api/tasks/T1/attempts',
      'GET /api/task-attempts/11',
      'PUT /api/task-attempts/11',
      'POST /api/task-attempts/11/events',
      'POST /api/task-attempts/11/submit',
      'POST /api/tutor/ask',
    ])
    expect(fetchImpl.mock.calls[5][1].body).toBe('{"chunkId":17127}')
    expect(fetchImpl.mock.calls[7][1].body).toBe('{"question":"q","taskAttemptId":11}')
  })

  it("reports the backend's error message and status", async () => {
    const api = taskApi(vi.fn().mockResolvedValue(new Response('{"error":"task attempt 11 is already submitted"}', { status: 409 })))
    await expect(api.getAttempt(11)).rejects.toMatchObject({ status: 409, message: 'task attempt 11 is already submitted' })
  })
})
