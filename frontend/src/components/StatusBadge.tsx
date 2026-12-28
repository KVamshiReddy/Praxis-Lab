/** A status label. The color only adds to the text; the text always says the status. */
export function StatusBadge({ kind, children }: { kind: string; children: string }) {
  return <span className={`badge badge-${kind}`}>{children}</span>
}
