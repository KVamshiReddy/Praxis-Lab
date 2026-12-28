import { useEffect, useState } from 'react'
import { Link, Outlet, useLocation } from 'react-router'
import './AppShell.css'
import { Banner } from './Banner'
import { Icon } from './Icon'
import { NavMenu } from './NavMenu'
import { RailSlotContext } from './railSlotContext'
import { Wordmark } from './Wordmark'

/** Banner on top, the side rail (a drawer below 900px), and the page in the main area. */
export function AppShell() {
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const [slot, setSlot] = useState<HTMLElement | null>(null)

  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  const close = () => setOpen(false)

  return (
    <div className={`shell${open ? ' shell-open' : ''}`}>
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <Banner />

      <header className="topbar">
        <Link to="/" className="topbar-brand" aria-label="Praxis Lab, Course Home">
          <Wordmark />
        </Link>
        <button
          type="button"
          className="btn btn-ghost menu-button"
          aria-label={open ? 'Close menu' : 'Open menu'}
          aria-expanded={open}
          aria-controls="rail"
          onClick={() => setOpen((o) => !o)}
        >
          <Icon name={open ? 'close' : 'menu'} size={20} />
        </button>
      </header>

      <div className="shell-body">
        <aside id="rail" className="rail" aria-label="Side menu">
          <Link to="/" className="rail-brand" onClick={close}>
            <Wordmark subline="Course AI Lab" />
          </Link>
          <NavMenu onNavigate={close} />
          <div className="rail-slot" ref={setSlot} />
          <div className="rail-foot">
            <ul className="rail-links">
              <li>
                <Link to="/sources" onClick={close}>
                  Sources
                </Link>
              </li>
              <li>
                <Link to="/how-it-works" onClick={close}>
                  How it works
                </Link>
              </li>
            </ul>
            <p className="rail-note">Works with your existing LMS</p>
          </div>
        </aside>
        {open && <button type="button" className="scrim" aria-label="Close menu" tabIndex={-1} onClick={close} />}

        <main id="main" className="main" tabIndex={-1}>
          <RailSlotContext.Provider value={slot}>
            <div key={pathname} className="page-enter">
              <Outlet />
            </div>
          </RailSlotContext.Provider>
        </main>
      </div>
    </div>
  )
}
