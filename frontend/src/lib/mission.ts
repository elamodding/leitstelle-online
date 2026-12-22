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

const PREFIX: Record<string, string> = { Personal: 'Fehlendes', Fahrzeuge: 'Fehlende', Ausstattung: 'Fehlende' }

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
