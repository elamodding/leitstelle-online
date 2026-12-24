import { isRinging } from './call'
import { formatNumber } from './format'
import { personsAtScene } from './persons'
import type { Mission, PersonKind, RequirementStatus } from './types'

export type MissionPhase = 'open' | 'enroute' | 'working'

/** Kennzeichnung der vom Team erzeugten Einsätze. */
export const SPECIAL_LABEL = { ADMIN: 'Admin-Einsatz', EVENT: 'Event', TEST: 'Testeinsatz' }

/** Rot = nichts alarmiert, Gelb = Anfahrt, Grün = Fahrzeuge vor Ort. */
export function phaseOf(mission: Mission): MissionPhase {
  // Läuft die Arbeit, kann das letzte Fahrzeug schon mit einem Patienten unterwegs sein.
  if (mission.vehiclesOnSite > 0 || mission.workEndsAt) return 'working'
  return mission.vehiclesEnroute > 0 ? 'enroute' : 'open'
}

/** Fortschritt der Abarbeitung von 0 bis 1. */
export function progressOf(mission: Mission, now: number): number {
  // Ein klingelnder Notruf hat noch keine Dauer.
  if (!mission.durationSeconds) return 0
  const total = mission.durationSeconds * 1000
  const remaining = mission.workEndsAt
    ? Math.min(mission.workRemainingMs, (new Date(mission.workEndsAt).getTime() - now) * mission.workSpeed)
    : mission.workRemainingMs
  return Math.min(1, Math.max(0, 1 - remaining / total))
}

/** Die Arbeit ist getan, es warten nur noch Patienten oder Gefangene auf Versorgung oder Transport. */
export const waitsForTransport = (mission: Mission) =>
  mission.workRemainingMs === 0 && !mission.workEndsAt && !isRinging(mission)

const PREFIX: Record<string, string> = { Personal: 'Fehlendes', Fahrzeuge: 'Fehlende', Ausstattung: 'Fehlende', Ausbildungen: 'Fehlende' }

/** Fehlende Anforderungen je Kategorie, z. B. „Fehlende Fahrzeuge: 2 Löschfahrzeuge, 1 Drehleiter“. */
export function missingLines(requirements: RequirementStatus[]): string[] {
  const groups = new Map<string, string[]>()
  for (const r of requirements) {
    if (r.present < r.required) {
      const list = groups.get(r.category) ?? []
      list.push(`${formatNumber(r.required - r.present)} ${r.label}`)
      groups.set(r.category, list)
    }
  }
  return [...groups].map(([category, items]) => `${PREFIX[category] ?? 'Fehlt:'} ${category}: ${items.join(', ')}`)
}

export const MISSION_SORTS = ['oldest', 'newest', 'distance', 'credits', 'shared'] as const
export type MissionSort = (typeof MISSION_SORTS)[number]

export type MissionScope = 'own' | 'alliance' | 'major'

/** Ein eigener, freigegebener Einsatz zählt zu beiden Gruppen. Großlagen gehören keinem Einzelnen. */
export function scopesOf(mission: Mission, me: number | undefined): MissionScope[] {
  if (mission.major) return ['major']
  const scopes: MissionScope[] = mission.ownerId === me ? ['own'] : []
  return mission.allianceId ? [...scopes, 'alliance'] : scopes
}

interface Point {
  lat: number
  lon: number
}

/** Luftlinie in Metern. Nur zum Sortieren, Fahrzeiten kommen immer aus dem Routing. */
export function airDistance(a: Point, b: Point): number {
  const rad = Math.PI / 180
  const x = (b.lon - a.lon) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  return Math.hypot(x, (b.lat - a.lat) * rad) * 6_371_000
}

/** Filtert und sortiert die Einsatzliste. Ohne Statusfilter erscheinen alle Einsätze, `persons` zeigt nur solche mit Personen. */
export function arrangeMissions(
  missions: Mission[],
  options: { phases: Set<MissionPhase>; persons?: Set<PersonKind>; search: string; sort: MissionSort; stations: Point[]; scopes?: Set<MissionScope>; me?: number },
): Mission[] {
  const text = options.search.trim().toLowerCase()
  const shown = missions.filter(
    (m) =>
      (!options.scopes?.size || scopesOf(m, options.me).some((s) => options.scopes?.has(s))) &&
      (!options.phases.size || options.phases.has(phaseOf(m))) &&
      (!options.persons?.size || [...options.persons].some((kind) => personsAtScene(m, kind).length)) &&
      `${m.keyword} ${m.previousKeyword ?? ''} ${m.address}`.toLowerCase().includes(text),
  )
  const nearest = new Map(
    options.sort === 'distance'
      ? shown.map((m) => [m.id, Math.min(...options.stations.map((s) => airDistance(s, m)))])
      : [],
  )
  const compare: Record<MissionSort, (a: Mission, b: Mission) => number> = {
    oldest: (a, b) => a.id - b.id,
    newest: (a, b) => b.id - a.id,
    distance: (a, b) => (nearest.get(a.id) ?? 0) - (nearest.get(b.id) ?? 0) || a.id - b.id,
    credits: (a, b) => b.credits - a.credits || a.id - b.id,
    shared: (a, b) => Number(!!b.allianceId) - Number(!!a.allianceId) || a.id - b.id,
  }
  return shown.sort(compare[options.sort])
}
