// The task attempt this browser is working on, per task, kept in localStorage (there are no accounts yet).

const PREFIX = 'praxis.taskAttempt.'

export function storedAttemptId(taskId: string): number | null {
  const v = window.localStorage.getItem(PREFIX + taskId)
  return v && /^\d+$/.test(v) ? Number(v) : null
}

export function storeAttemptId(taskId: string, attemptId: number) {
  window.localStorage.setItem(PREFIX + taskId, String(attemptId))
}
