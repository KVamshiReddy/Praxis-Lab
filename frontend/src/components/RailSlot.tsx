import { useContext, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { RailSlotContext } from './railSlotContext'

/** Renders its children into the side rail (for example the tutor's session cost card). */
export function RailSlot({ children }: { children: ReactNode }) {
  const target = useContext(RailSlotContext)
  return target ? createPortal(children, target) : null
}
