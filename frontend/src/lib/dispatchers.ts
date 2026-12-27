import { isUnfinished } from './construction'
import type { Building, Dispatcher } from './types'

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

/** Fertige Leitstellen, auch die in einer Berufsfeuerwehr. */
export const centersOf = (buildings: Iterable<Building>, userId: number) =>
  [...buildings].filter((b) => b.userId === userId && b.control && !isUnfinished(b))

/** Nur zum Vergleichen, dafür reicht eine ebene Rechnung. */
const distance = (a: Building, b: Building) => ((a.lon - b.lon) * Math.cos((a.lat * Math.PI) / 180)) ** 2 + (a.lat - b.lat) ** 2

/** Ohne Festlegung die nächste Leitstelle mit fertig ausgebildeten Disponenten, sonst die nächste überhaupt. Wie im Backend. */
export function nearestCenter(station: Building, centers: Building[]): Building | undefined {
  const now = Date.now()
  const manned = centers.filter((c) => c.control!.dispatchers.some((d) => !inTraining(d, now)))
  return [...(manned.length ? manned : centers)].sort((a, b) => distance(station, a) - distance(station, b) || a.id - b.id)[0]
}

/** Zuständige Leitstelle einer Wache. */
export const centerOf = (station: Building, centers: Building[]) =>
  centers.find((c) => c.id === station.centerId) ?? nearestCenter(station, centers)
