/**
 * Decorative hero diagram: a document card, a dotted amber thread from its highlighted line to a
 * "Verified" box, and a "Real source" box that gets a soft highlighter sweep now and then.
 */
export function HeroDiagram() {
  return (
    <svg
      className="hero-diagram"
      viewBox="0 0 300 200"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      focusable="false"
    >
      {/* Document card */}
      <rect x="10.5" y="30.5" width="96" height="136" rx="7" fill="var(--ground)" stroke="var(--rule-strong)" />
      <line x1="26" y1="56" x2="90" y2="56" stroke="var(--muted)" strokeWidth="2" strokeLinecap="round" />
      <line x1="26" y1="72" x2="78" y2="72" stroke="var(--rule-strong)" strokeWidth="2" strokeLinecap="round" />
      <rect x="25.5" y="86.5" width="58" height="13" rx="2" fill="var(--accent-soft)" stroke="var(--accent)" />
      <line x1="26" y1="116" x2="90" y2="116" stroke="var(--rule-strong)" strokeWidth="2" strokeLinecap="round" />
      <line x1="26" y1="132" x2="70" y2="132" stroke="var(--rule-strong)" strokeWidth="2" strokeLinecap="round" />

      {/* Dotted amber thread from the highlighted line to "Verified" */}
      <path
        className="hero-thread"
        d="M84 93 C 130 93, 140 62, 186 62"
        stroke="var(--accent)"
        strokeWidth="1.5"
        strokeLinecap="round"
        strokeDasharray="2 5"
      />

      {/* Verified */}
      <rect x="186.5" y="40.5" width="100" height="44" rx="6" fill="var(--surface)" stroke="var(--accent)" />
      <text x="200" y="67" fill="var(--ink)" fontSize="13" fontFamily="var(--font-body)">
        Verified
      </text>

      {/* Real source, with a highlighter sweep */}
      <rect x="186.5" y="104.5" width="100" height="44" rx="6" fill="var(--surface)" stroke="var(--rule-strong)" />
      <rect className="hero-sweep" x="196" y="118" width="80" height="16" rx="2" fill="var(--accent-soft)" />
      <text x="200" y="131" fill="var(--muted)" fontSize="13" fontFamily="var(--font-body)">
        Real source
      </text>
    </svg>
  )
}
