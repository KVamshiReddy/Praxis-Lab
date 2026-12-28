interface Props {
  label: string
  title: string
  text: string
  facts: [string, string]
}

/** One of the three "how it works" steps on the home page. */
export function StepCard({ label, title, text, facts }: Props) {
  return (
    <li className="card card-hover step-card">
      <span className="label">{label}</span>
      <h3 className="step-title">{title}</h3>
      <p className="step-text">{text}</p>
      <p className="step-facts">
        <span>{facts[0]}</span>
        <span>{facts[1]}</span>
      </p>
    </li>
  )
}
