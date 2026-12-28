export type LogoVariant = 'color' | 'mono' | 'onDark'

interface Props {
  size?: number
  variant?: LogoVariant
  className?: string
}

/**
 * Logo 04, Vernier Caliper. Two jaws and a small square between them.
 * color: jaws in the current text color, square in the accent.
 * mono: everything in the current text color.
 * onDark: jaws in --ink, square in --accent.
 */
export function Logo({ size = 32, variant = 'onDark', className }: Props) {
  const jaws = variant === 'onDark' ? 'var(--ink)' : 'currentColor'
  const square = variant === 'mono' ? 'currentColor' : 'var(--accent)'
  return (
    <svg
      className={className}
      width={size}
      height={size}
      viewBox="0 0 32 32"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      focusable="false"
      data-variant={variant}
    >
      <path d="M5 5H17V10H10V22H5V5Z" fill={jaws} />
      <path d="M27 27H15V22H22V10H27V27Z" fill={jaws} />
      <rect x="13" y="13" width="6" height="6" fill={square} />
    </svg>
  )
}
