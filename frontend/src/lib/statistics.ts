import type { Statistics } from './types'

/** Anteil der rechtzeitig erreichten Einsätze, ohne gezählten Einsatz `undefined`. */
export function inTimeShare(response: Statistics['response']): number | undefined {
  const all = response.inTime + response.late + response.missed
  return all ? response.inTime / all : undefined
}
