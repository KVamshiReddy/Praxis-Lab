import { createContext } from 'react'

/** The element in the side rail, under the menu, where a page can show extra content. */
export const RailSlotContext = createContext<HTMLElement | null>(null)
