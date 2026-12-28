import { useEffect } from 'react'

/** Sets the browser tab title: "Source Tutor · Praxis Lab", or "Praxis Lab" with no page title. */
export function usePageTitle(title?: string) {
  useEffect(() => {
    document.title = title ? `${title} · Praxis Lab` : 'Praxis Lab'
  }, [title])
}
