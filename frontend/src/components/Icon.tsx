// Simple 16px line icons. Decorative only: the text next to each icon names it.

const PATHS = {
  home: 'M2.5 2.5h4.5v4.5H2.5zM9 2.5h4.5v4.5H9zM2.5 9h4.5v4.5H2.5zM9 9h4.5v4.5H9z',
  chat: 'M2.5 3.5h11v7.5H7l-3 2.5V11H2.5z',
  tasks: 'M2.5 2.5h11v11h-11zM5 8l2 2 4-4',
  agent: 'M8 1.5v2M8 12.5v2M1.5 8h2M12.5 8h2M5 5h6v6H5zM7 7.5h.01M9 7.5h.01',
  chart: 'M2.5 2.5v11h11M5 10.5l2.5-3 2 2 3.5-4.5',
  doc: 'M4 1.5h5.5l3 3v10H4zM9.5 1.5v3h3M6 8h4.5M6 10.5h4.5',
  info: 'M8 1.75a6.25 6.25 0 1 0 0 12.5 6.25 6.25 0 0 0 0-12.5zM8 7v4.5M8 4.75h.01',
  menu: 'M2.5 4h11M2.5 8h11M2.5 12h11',
  close: 'M3.5 3.5l9 9M12.5 3.5l-9 9',
  arrow: 'M3 8h10M9 4l4 4-4 4',
  back: 'M13 8H3M7 4L3 8l4 4',
} as const

export type IconName = keyof typeof PATHS

export function Icon({ name, size = 16 }: { name: IconName; size?: number }) {
  return (
    <svg
      className="icon"
      width={size}
      height={size}
      viewBox="0 0 16 16"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.25"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d={PATHS[name]} />
    </svg>
  )
}
