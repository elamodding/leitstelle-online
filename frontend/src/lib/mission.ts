import { formatNumber } from './format'
import type { Mission, RequirementStatus } from './types'

export type MissionPhase = 'open' | 'enroute' | 'working'

/** Rot = nichts alarmiert, Gelb = Anfahrt, Grün = Fahrzeuge vor Ort. */
export function phaseOf(mission: Mission): MissionPhase {
  if (mission.vehiclesOnSite > 0) return 'working'
  return mission.vehiclesEnroute > 0 ? 'enroute' : 'open'
}

/** Fortschritt der Abarbeitung von 0 bis 1. */
export function progressOf(mission: Mission, now: number): number {
  const total = mission.durationSeconds * 1000
  const remaining = mission.workEndsAt
    ? Math.min(mission.workRemainingMs, new Date(mission.workEndsAt).getTime() - now)
    : mission.workRemainingMs
  return Math.min(1, Math.max(0, 1 - remaining / total))
}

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

export const MISSION_SORTS = ['oldest', 'newest', 'distance', 'credits'] as const
export type MissionSort = (typeof MISSION_SORTS)[number]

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

/** Filtert und sortiert die Einsatzliste. Ohne Statusfilter erscheinen alle Einsätze. */
export function arrangeMissions(
  missions: Mission[],
  options: { phases: Set<MissionPhase>; search: string; sort: MissionSort; stations: Point[] },
): Mission[] {
  const text = options.search.trim().toLowerCase()
  const shown = missions.filter(
    (m) =>
      (!options.phases.size || options.phases.has(phaseOf(m))) &&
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
  }
  return shown.sort(compare[options.sort])
}
