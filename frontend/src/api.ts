// Mirrors backend TutorController.AskRequest and TutorResponse (com.praxis.lab.tutor).

export type Status = 'ANSWERED' | 'ABSTAINED' | 'REFUSED'

export interface Citation {
  n: number
  /** The chunks row the passage came from; logged when a task attempt's student opens it. */
  chunkId: number
  registryNo: number | null
  title: string | null
  section: string | null
  contextHeader: string | null
  /** First 240 characters of the passage, whitespace collapsed. */
  snippet: string
  /** Full passage with line breaks kept, cut at 4,000 characters with "..." added. */
  text: string
}

export interface Usage {
  inputTokens: number
  outputTokens: number
  costUsd: number
}

export interface TutorResponse {
  status: Status
  reason: string | null
  answer: string
  citations: Citation[]
  usage: Usage
}

export type ErrorKind = 'bad-request' | 'not-found' | 'conflict' | 'unavailable' | 'server' | 'network'

export class TutorError extends Error {
  readonly kind: ErrorKind
  readonly status?: number

  constructor(kind: ErrorKind, message: string, status?: number) {
    super(message)
    this.kind = kind
    this.status = status
  }
}

export interface AskOptions {
  studentId?: number
  /** Links the question and reply to a job task attempt. */
  taskAttemptId?: number
}

/** POST /api/tutor/ask. Without a studentId the backend uses the seeded demo student. */
export async function askTutor(
  question: string,
  options?: AskOptions,
  fetchImpl: typeof fetch = fetch,
): Promise<TutorResponse> {
  let res: Response
  try {
    res = await fetchImpl('/api/tutor/ask', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ question, ...options }),
    })
  } catch {
    throw new TutorError('network', "Couldn't reach the backend. Check that it is running, then retry.")
  }
  if (res.ok) {
    return (await res.json()) as TutorResponse
  }
  switch (res.status) {
    case 400:
      throw new TutorError('bad-request', 'The question was not accepted. Keep it under 1,000 characters.', 400)
    case 404:
      throw new TutorError('not-found', 'Student or task attempt not found. The seeded demo student may be missing.', 404)
    case 409:
      throw new TutorError('conflict', 'This task attempt is already submitted, so no more questions can be added.', 409)
    case 503:
      throw new TutorError('unavailable', 'The tutor model is unavailable right now. Try again in a moment.', 503)
    default:
      throw new TutorError('server', `The server returned an error (${res.status}). Try again.`, res.status)
  }
}

/** Mirrors backend StudentUsageController.StudentUsage. Amounts in USD. */
export interface StudentUsage {
  studentId: number
  usedUsd: number
  capUsd: number
  remainingUsd: number
}

/** GET /api/students/{id}/usage; "demo" is the seeded demo student the tutor uses by default. */
export async function fetchUsage(
  studentId: number | 'demo' = 'demo',
  fetchImpl: typeof fetch = fetch,
): Promise<StudentUsage> {
  const res = await fetchImpl(`/api/students/${studentId}/usage`)
  if (!res.ok) throw new Error(`usage request failed (${res.status})`)
  return (await res.json()) as StudentUsage
}

// Job tasks. Mirrors backend com.praxis.lab.jobtask (JobTaskController, TaskAttemptService, TaskAttempt).

export interface TaskCard {
  id: string
  title: string
  companies: string[]
  teaser: string
  checks: number
}

export interface TaskDetail {
  id: string
  title: string
  brief: string
  companies: string[]
  checks: { id: string; label: string }[]
}

export type CheckStatus = 'VERIFIED' | 'NOT_VERIFIED' | 'MISTAKE_FOUND'

export interface CheckRow {
  /** A task check's id, or null for "Other". */
  checkId: string | null
  label: string
  value: string
  status: CheckStatus
  note: string
}

export interface Reflections {
  aiHelped: string
  checked: string
  nextTime: string
}

export interface AttemptQuestion {
  id: number
  question: string
  response: TutorResponse
  askedAt: string
}

export interface Attempt {
  id: number
  taskId: string
  studentId: number
  status: 'DRAFT' | 'SUBMITTED'
  answer: string
  reflections: Reflections
  checks: CheckRow[]
  questions: AttemptQuestion[]
  createdAt: string
  updatedAt: string
  submittedAt: string | null
}

export interface AttemptSummary {
  attemptId: number
  status: 'DRAFT' | 'SUBMITTED'
  submittedAt: string | null
  questionsAsked: number
  citationsOpened: number
  checks: number
  verified: number
  notVerified: number
  mistakesFound: number
  reflectionsFilled: number
  answerWords: number
}

export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function call<T>(url: string, init: RequestInit | undefined, fetchImpl: typeof fetch): Promise<T> {
  let res: Response
  try {
    res = await fetchImpl(url, init)
  } catch {
    throw new ApiError(0, "Couldn't reach the backend. Check that it is running, then retry.")
  }
  if (!res.ok) {
    let message = `The server returned an error (${res.status}).`
    try {
      const body = (await res.json()) as { error?: string; message?: string }
      message = body.error ?? body.message ?? message
    } catch {
      // keep the generic message
    }
    throw new ApiError(res.status, message)
  }
  return (res.status === 204 ? undefined : await res.json()) as T
}

const json = (method: string, body: unknown): RequestInit => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
})

export interface TaskApi {
  listTasks(): Promise<TaskCard[]>
  getTask(id: string): Promise<TaskDetail>
  startAttempt(taskId: string): Promise<Attempt>
  getAttempt(id: number): Promise<Attempt>
  saveAttempt(id: number, body: { answer: string; checks: CheckRow[]; reflections: Reflections }): Promise<Attempt>
  citationOpened(id: number, chunkId: number): Promise<void>
  submitAttempt(id: number): Promise<AttemptSummary>
  ask(question: string, taskAttemptId: number): Promise<TutorResponse>
}

export function taskApi(fetchImpl: typeof fetch = (...a) => fetch(...a)): TaskApi {
  return {
    listTasks: () => call('/api/tasks', undefined, fetchImpl),
    getTask: (id) => call(`/api/tasks/${encodeURIComponent(id)}`, undefined, fetchImpl),
    startAttempt: (taskId) => call(`/api/tasks/${encodeURIComponent(taskId)}/attempts`, json('POST', {}), fetchImpl),
    getAttempt: (id) => call(`/api/task-attempts/${id}`, undefined, fetchImpl),
    saveAttempt: (id, body) => call(`/api/task-attempts/${id}`, json('PUT', body), fetchImpl),
    citationOpened: (id, chunkId) => call(`/api/task-attempts/${id}/events`, json('POST', { chunkId }), fetchImpl),
    submitAttempt: (id) => call(`/api/task-attempts/${id}/submit`, { method: 'POST' }, fetchImpl),
    ask: (question, taskAttemptId) => askTutor(question, { taskAttemptId }, fetchImpl),
  }
}

// Sources. Mirrors backend com.praxis.lab.sources.Source (GET /api/sources).

export interface Source {
  id: number
  registryNo: number | null
  companyOrPublisher: string
  title: string
  docType: string
  period: string | null
  url: string | null
  dateAdded: string | null
  seeded: boolean
}

/** GET /api/sources: the source registry rows the tutor answers from. */
export async function fetchSources(fetchImpl: typeof fetch = fetch): Promise<Source[]> {
  let res: Response
  try {
    res = await fetchImpl('/api/sources')
  } catch {
    throw new ApiError(0, "Couldn't reach the backend. Check that it is running, then retry.")
  }
  if (!res.ok) throw new ApiError(res.status, `The server returned an error (${res.status}).`)
  return (await res.json()) as Source[]
}
