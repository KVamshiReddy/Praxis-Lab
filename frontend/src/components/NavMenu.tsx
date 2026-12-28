import { NavLink } from 'react-router'
import { Icon, type IconName } from './Icon'

interface Item {
  to: string
  label: string
  icon: IconName
  preview?: boolean
}

const MENU: Item[] = [
  { to: '/', label: 'Course Home', icon: 'home' },
  { to: '/tutor', label: 'Source Tutor', icon: 'chat' },
  { to: '/tasks', label: 'Job Tasks', icon: 'tasks' },
  { to: '/agent-lab', label: 'Agent Lab', icon: 'agent', preview: true },
  { to: '/results', label: 'Professor View', icon: 'chart', preview: true },
]

export function NavMenu({ onNavigate }: { onNavigate?: () => void }) {
  return (
    <nav className="nav" aria-label="Main">
      <ul>
        {MENU.map((item) => (
          <li key={item.to}>
            <NavLink
              to={item.to}
              end={item.to === '/'}
              className={({ isActive }) => `nav-item${isActive ? ' nav-active' : ''}`}
              onClick={onNavigate}
            >
              <Icon name={item.icon} />
              <span className="nav-label">{item.label}</span>
              {item.preview && <span className="tag nav-tag">Preview</span>}
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  )
}
