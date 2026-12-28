export type Route = { page: 'tutor' } | { page: 'tasks' } | { page: 'task'; id: string }

/** "#tasks/T1" → the task page; "#tasks" → the task list; anything else → the tutor. */
export function parseRoute(hash: string): Route {
  const h = hash.replace(/^#\/?/, '')
  const task = h.match(/^tasks\/([A-Za-z0-9-]+)$/)
  if (task) return { page: 'task', id: task[1] }
  if (h === 'tasks') return { page: 'tasks' }
  return { page: 'tutor' }
}
