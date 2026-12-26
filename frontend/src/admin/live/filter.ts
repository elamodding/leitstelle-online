import type { LiveMission, LiveVehicle } from '../types'

export interface SituationFilter {
  text: string
  /** Nur ein Spieler oder ein Verbund. */
  userId?: number
  allianceId?: number
  /** Nur vom Team erzeugte Einsätze. */
  special: boolean
}

const matches = (filter: SituationFilter, item: { userId: number; allianceId?: number }, text: string) =>
  (filter.userId === undefined || item.userId === filter.userId) &&
  (filter.allianceId === undefined || item.allianceId === filter.allianceId) &&
  text.toLowerCase().includes(filter.text.trim().toLowerCase())

export const filterMissions = (list: Iterable<LiveMission>, filter: SituationFilter) =>
  [...list].filter((m) => (!filter.special || m.special && m.special !== 'ALLIANCE_EVENT') && matches(filter, m, `${m.keyword} ${m.address} ${m.owner}`))

/** Bei einer Einsatzauswahl bleiben auch alle Fahrzeuge auf dem Weg zu einem gezeigten Einsatz sichtbar. */
export function filterVehicles(list: Iterable<LiveVehicle>, filter: SituationFilter, missions: Set<number>) {
  return [...list].filter((v) => (v.missionId !== undefined && missions.has(v.missionId)) ||
    (!filter.special && matches(filter, v, `${v.callsign} ${v.owner}`)))
}
