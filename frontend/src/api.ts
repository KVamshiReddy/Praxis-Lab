// Mirrors backend TutorController.AskRequest and TutorResponse (com.praxis.lab.tutor).

export type Status = 'ANSWERED' | 'ABSTAINED' | 'REFUSED'

export interface Citation {
  n: number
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

export type ErrorKind = 'bad-request' | 'not-found' | 'unavailable' | 'server' | 'network'

export class TutorError extends Error {
  readonly kind: ErrorKind
  readonly status?: number

  constructor(kind: ErrorKind, message: string, status?: number) {
    super(message)
    this.kind = kind
    this.status = status
  }
}

/** POST /api/tutor/ask. Without a studentId the backend uses the seeded demo student. */
export async function askTutor(
  question: string,
  studentId?: number,
  fetchImpl: typeof fetch = fetch,
): Promise<TutorResponse> {
  let res: Response
  try {
    res = await fetchImpl('/api/tutor/ask', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(studentId === undefined ? { question } : { studentId, question }),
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
      throw new TutorError('not-found', 'Student not found. The seeded demo student may be missing.', 404)
    case 503:
      throw new TutorError('unavailable', 'The tutor model is unavailable right now. Try again in a moment.', 503)
    default:
      throw new TutorError('server', `The server returned an error (${res.status}). Try again.`, res.status)
  }
}
