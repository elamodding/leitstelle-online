export interface Datum {
  at: string
  value: number
}

const STEPS = [1, 2, 2.5, 5, 10]

/**
 * Runde Achsenwerte, die `min` bis `max` abdecken. `whole` verhindert halbe Spieler oder Einsätze.
 * Liegen alle Werte gleichauf, entsteht trotzdem eine Achse mit Höhe.
 */
export function ticksFor(min: number, max: number, whole = true, count = 4): number[] {
  const span = max - min || Math.abs(max) || 1
  const raw = span / count
  const power = 10 ** Math.floor(Math.log10(raw))
  let step = (STEPS.find((s) => s * power >= raw) ?? 10) * power
  if (whole) step = Math.max(1, Math.ceil(step))
  const first = Math.floor(min / step) * step
  const ticks = [first]
  while (ticks.at(-1)! < max || ticks.length < 2) ticks.push(first + ticks.length * step)
  return ticks
}

/** Nummer des Werts, dessen Zeitpunkt `time` am nächsten liegt. */
export function nearest(data: Datum[], time: number): number {
  let best = 0
  data.forEach((d, i) => {
    if (Math.abs(Date.parse(d.at) - time) < Math.abs(Date.parse(data[best]!.at) - time)) best = i
  })
  return best
}

const compact = new Intl.NumberFormat('de-DE', { notation: 'compact', maximumFractionDigits: 1 })
const full = new Intl.NumberFormat('de-DE')
export const formatAxis = (value: number, max: number) => (max < 10_000 ? full : compact).format(value)

const HOUR = 3_600_000

/** Beschriftete Zeitpunkte: volle 6 Stunden, über mehrere Tage nur Mitternacht (Ortszeit). */
export function timeTicks(start: number, end: number): number[] {
  const hours = end - start > 48 * HOUR ? 24 : end - start > 12 * HOUR ? 6 : 1
  const date = new Date(start)
  date.setMinutes(0, 0, 0)
  const ticks: number[] = []
  for (; date.getTime() <= end; date.setHours(date.getHours() + 1)) {
    if (date.getTime() >= start && date.getHours() % hours === 0) ticks.push(date.getTime())
  }
  return ticks
}
