import { Link } from 'react-router'
import { usePageTitle } from '../../components/usePageTitle'
import './Info.css'

export function NotFoundPage() {
  usePageTitle('Page not found')
  return (
    <section className="card not-found" aria-labelledby="nf-title">
      <span className="label">404</span>
      <h1 id="nf-title">Page not found</h1>
      <p className="muted">This page does not exist. Check the address, or go back to the course home.</p>
      <Link className="btn btn-primary" to="/">
        Go to Course Home
      </Link>
    </section>
  )
}
