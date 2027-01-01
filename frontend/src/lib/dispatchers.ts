import { isUnfinished } from './construction'
import type { Building, ControlGear, Dispatcher, Limits, Org, Shift } from './types'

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

/** Ohne Festlegung zuständig, auch wenn dort noch niemand arbeitet. */
export const nearestCenter = (station: Building, centers: Building[]): Building | undefined =>
  [...centers].sort((a, b) => distance(station, a) - distance(station, b) || a.id - b.id)[0]

/** Zuständige Leitstelle einer Wache. */
export const centerOf = (station: Building, centers: Building[]) =>
  centers.find((c) => c.id === station.centerId) ?? nearestCenter(station, centers)

/** Vertretung, solange in der nächsten Leitstelle noch niemand fertig ausgebildet ist. Bei fester Zuordnung gibt es keine. Wie im Backend. */
export function standInOf(station: Building, centers: Building[], now: number): Building | undefined {
  if (centers.some((c) => c.id === station.centerId)) return undefined
  const working = nearestCenter(station, centers.filter((c) => c.control!.dispatchers.some((d) => !inTraining(d, now))))
  return working?.id === nearestCenter(station, centers)?.id ? undefined : working
}

export const SHIFTS: Record<Shift, { label: string; hours: string; from: number; to: number }> = {
  ALWAYS: { label: 'Rund um die Uhr', hours: 'immer', from: 0, to: 24 },
  EARLY: { label: 'Frühschicht', hours: '6 bis 14 Uhr', from: 6, to: 14 },
  LATE: { label: 'Spätschicht', hours: '14 bis 22 Uhr', from: 14, to: 22 },
  NIGHT: { label: 'Nachtschicht', hours: '22 bis 6 Uhr', from: 22, to: 6 },
}
const HOUR = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', hour: 'numeric', hourCycle: 'h23' })

export function onShift(d: Dispatcher, now: number): boolean {
  const { from, to } = SHIFTS[d.shift]
  const hour = Number.parseInt(HOUR.format(now), 10)
  return from < to ? hour >= from && hour < to : hour >= from || hour < to
}

/** Gerade auf einem Fachlehrgang. */
export const onCourse = (d: Dispatcher, now: number) => !!d.focusUntil && new Date(d.focusUntil).getTime() > now

type Rules = Pick<Limits, 'dispatchPerDay' | 'dispatchCredits' | 'dispatchLevel2' | 'dispatchLevel3' | 'dispatchLevel4' | 'dispatchLevel5' | 'dispatchLevelMissions'
  | 'dispatchLevelCredits' | 'dispatchLeadMissions' | 'dispatchFocusCredits'>
const steps = (r: Rules) => [r.dispatchLevel2, r.dispatchLevel3, r.dispatchLevel4, r.dispatchLevel5]

/** Stufe 1 bis 5. */
export const levelOf = (d: Dispatcher, r: Rules) => 1 + steps(r).filter((n) => d.experience >= n).length
/** So viele Einsätze fehlen bis zur nächsten Stufe, ohne Angabe ist die höchste erreicht. */
export function toNextLevel(d: Dispatcher, r: Rules): number | undefined {
  const next = steps(r).filter((n) => d.experience < n).sort((a, b) => a - b)[0]
  return next === undefined ? undefined : next - d.experience
}

/** Einsätze am Tag, wie im Backend. */
export const quotaOf = (d: Dispatcher, control: NonNullable<Building['control']>, r: Rules) =>
  r.dispatchPerDay + control.gear.perDay + (levelOf(d, r) - 1) * r.dispatchLevelMissions + (control.dispatchers.some((o) => o.lead) ? r.dispatchLeadMissions : 0)

/** Anteil der Credits, 0 bis 1. Mit `org` für einen Einsatz dieser Organisation. */
export const shareOf = (d: Dispatcher, gear: ControlGear, r: Rules, org?: Org) =>
  Math.min(1, r.dispatchCredits + gear.credits / 100 + (levelOf(d, r) - 1) * r.dispatchLevelCredits + (org && d.focus === org ? r.dispatchFocusCredits : 0))

/** Was eine Erweiterung der Leitstelle bringt, als kurze Schilder. */
export function controlGains(gear?: Partial<ControlGear>): string[] {
  if (!gear) return []
  return [gear.desks && `+${gear.desks} Arbeitsplätze für Disponenten`, gear.perDay && `+${gear.perDay} Einsätze je Disponent und Tag`, gear.speed && `Pause zwischen Einsätzen ${gear.speed} % kürzer`,
    gear.credits && `+${gear.credits} Prozentpunkte Credits`, gear.training && `Ausbildung ${gear.training} % kürzer`, gear.courses && 'Fachlehrgänge für Disponenten',
    gear.turnout && `Hauptamtliche rücken ${gear.turnout} % schneller aus`].filter((t) => !!t) as string[]
}
