import { formatDuration, formatNumber } from './format'
import type { ClinicClosure, ClinicDetail, ClinicPart, ClinicPatient, ClinicStep, Station } from './types'

/** Bereich in den Schildern der Ausbau-Seite, Einzahl und Mehrzahl. */
export const STATIONS: Record<Exclude<Station, 'WARD'>, [string, string]> = {
  EMERGENCY: ['Platz in der Notaufnahme', 'Plätze in der Notaufnahme'],
  SHOCK: ['Schockraum', 'Schockräume'],
  IMAGING: ['Platz in der Bildgebung', 'Plätze in der Bildgebung'],
  THEATRE: ['OP-Saal', 'OP-Säle'],
  CATH: ['Herzkatheterlabor', 'Herzkatheterlabore'],
  INTENSIVE: ['Intensivplatz', 'Intensivplätze'],
  STROKE: ['Platz in der Stroke Unit', 'Plätze in der Stroke Unit'],
  DELIVERY: ['Kreißsaal', 'Kreißsäle'],
  THERAPY: ['Therapieraum', 'Therapieräume'],
  ENDOSCOPY: ['Platz in der Endoskopie', 'Plätze in der Endoskopie'],
  DIALYSIS: ['Dialyseplatz', 'Dialyseplätze'],
  INFUSION: ['Platz in der Infusionsambulanz', 'Plätze in der Infusionsambulanz'],
  BURN: ['Bett für Brandverletzte', 'Betten für Brandverletzte'],
  ISOLATION: ['Isolierzimmer', 'Isolierzimmer'],
  REHAB: ['Rehaplatz', 'Rehaplätze'],
}

/** Was eine Erweiterung zum Klinikbetrieb beiträgt, als kurze Schilder. */
export function clinicGains(part?: ClinicPart): string[] {
  if (!part) return []
  const stations = Object.entries(part.stations ?? {}).filter(([, n]) => n).map(([key, n]) => `+${n} ${STATIONS[key as keyof typeof STATIONS][n === 1 ? 0 : 1]}`)
  return [...stations, part.speed && `Behandlung ${part.speed} % schneller`, part.walkIns && `+${part.walkIns} % Patienten, die von selbst kommen`,
    part.income && `+${part.income} % Credits für sie und für die Reha`,
    part.ambulances && `${formatNumber(part.ambulances)} Krankenwagen für Verlegungen`].filter((t) => !!t) as string[]
}

const at = (iso: string) => new Date(iso).getTime()

/** So lange bleibt die Klinik noch abgemeldet, leer = sie nimmt Notfälle an. */
export const closedFor = (closure: ClinicClosure | undefined, now: number) => (closure && at(closure.until) > now ? formatDuration((at(closure.until) - now) / 1000) : '')

export interface Whereabouts {
  /** Laufender Schritt oder der, auf den der Patient wartet. */
  step?: ClinicStep
  waiting: boolean
}

export function whereabouts(patient: ClinicPatient, now: number): Whereabouts {
  const running = patient.steps.find((s) => at(s.start) <= now && at(s.end) > now)
  return { step: running ?? patient.steps.find((s) => at(s.start) > now), waiting: !running && patient.steps.some((s) => at(s.start) > now) }
}

export interface RoomState {
  key: Station
  label: string
  places?: number
  busy: number
  waiting: number
}

/** Belegung je Bereich, laufend aus den Behandlungsschritten berechnet. */
export function roomStates(detail: ClinicDetail, now: number): RoomState[] {
  const places = detail.patients.map((p) => whereabouts(p, now)).filter((w) => w.step)
  return detail.rooms.map((room) => {
    const here = places.filter((w) => (w.step!.room ?? w.step!.station) === room.label)
    return { key: room.station, label: room.label, places: room.places, busy: here.filter((w) => !w.waiting).length, waiting: here.filter((w) => w.waiting).length }
  })
}

/** Anteil eines Schritts am ganzen Aufenthalt und wie weit er ist, für die Zeitleiste. */
export function timeline(patient: ClinicPatient, now: number) {
  const from = at(patient.arrivedAt)
  const total = Math.max(1, at(patient.endsAt) - from)
  return patient.steps.map((s) => ({
    step: s,
    left: (100 * (at(s.start) - from)) / total,
    width: (100 * (at(s.end) - at(s.start))) / total,
    done: Math.min(100, Math.max(0, (100 * (now - at(s.start))) / Math.max(1, at(s.end) - at(s.start)))),
  }))
}

export const ratingText = (rating: number) => (rating >= 85 ? 'hervorragend' : rating >= 70 ? 'gut' : rating >= 50 ? 'mittelmäßig' : 'schlecht')

/** Die letzten 14 Tage, auch solche ohne Betrieb. */
export function lastDays<D extends { day: string }>(detail: { days: D[] }, now: number, value: (day: D) => number) {
  const known = new Map(detail.days.map((d) => [d.day, value(d)]))
  return Array.from({ length: 14 }, (_, i) => {
    const day = new Date(now - (13 - i) * 86_400_000)
    const key = day.toLocaleDateString('sv-SE', { timeZone: 'Europe/Berlin' })
    return { label: day.toLocaleDateString('de-DE', { day: 'numeric', month: 'numeric', timeZone: 'Europe/Berlin' }),
      name: day.toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'Europe/Berlin' }), value: known.get(key) ?? 0 }
  })
}
