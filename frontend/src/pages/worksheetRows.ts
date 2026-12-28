import type { CheckRow } from '../api'

/** A worksheet row with a stable key, so React keeps inputs in place when rows are removed. */
export interface Row extends CheckRow {
  key: number
}

let nextRowKey = 1

export function newRowKey() {
  return nextRowKey++
}
