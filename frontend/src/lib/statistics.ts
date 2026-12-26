import type { Statistics } from './types'

/** Anteil der rechtzeitig erreichten Einsätze, ohne gezählten Einsatz `undefined`. */
export function inTimeShare(response: Statistics['response']): number | undefined {
  const all = response.inTime + response.late + response.missed
  return all ? response.inTime / all : undefined
}

const short = new Intl.DateTimeFormat('de-DE', { day: '2-digit', month: '2-digit', timeZone: 'Europe/Berlin' })
const long = new Intl.DateTimeFormat('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Europe/Berlin' })
export const shortDay = (day: string) => short.format(new Date(day))
export const dayName = (day: string) => long.format(new Date(day))

/** Vergleich mit dem Zeitraum davor, etwa „12 % mehr“. */
export function change(value: number, before: number): string {
  if (value === before) return 'unverändert'
  if (!before) return 'davor keine'
  const percent = Math.round(Math.abs(value / before - 1) * 100)
  return percent ? `${percent} % ${value > before ? 'mehr' : 'weniger'}` : 'fast unverändert'
}
