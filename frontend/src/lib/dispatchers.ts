import type { Dispatcher } from './types'

const DAY = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Berlin' })

export const inTraining = (d: Dispatcher, now: number) => new Date(d.trainedAt).getTime() > now

/** Fortschritt der Ausbildung, 0 bis 1. */
export function trainingShare(d: Dispatcher, now: number): number {
  const start = new Date(d.hiredAt).getTime()
  const total = new Date(d.trainedAt).getTime() - start
  return total <= 0 ? 1 : Math.min(1, Math.max(0, (now - start) / total))
}

/** Der Zähler gilt nur für seinen Tag nach deutscher Zeit, um Mitternacht beginnt er von vorn. */
export const handledToday = (d: Dispatcher, now: number) => (d.day === DAY.format(now) ? d.handled : 0)
