import type { Mission, PlayerSettings, Training, TravelTime, Vehicle, VehicleType } from './types'

export const DISTANCES = [1, 5, 10, 20, 40, 50, 100, 200, 300, 400]
/** 0 = unbegrenzt */
export const AIR_DISTANCES = [50, 100, 200, 500, 1000, 0]

export interface VehicleTab {
  key: string
  label: string
  matches: (type: VehicleType) => boolean
}

const hasRole = (type: VehicleType, role: string) => type.capabilities.roles?.includes(role) ?? false
const byOrg = (org: string) => (type: VehicleType) => type.org === org

/** Reiter über den freien Fahrzeugen. Neue Organisationen brauchen hier nur einen Eintrag. */
export const VEHICLE_TABS: VehicleTab[] = [
  { key: 'all', label: 'Alle', matches: () => true },
  { key: 'lf', label: 'LF', matches: (t) => hasRole(t, 'LF') },
  { key: 'fire', label: 'FW Andere', matches: (t) => t.org === 'fire' && !hasRole(t, 'LF') },
  { key: 'ems', label: 'Rettung', matches: byOrg('ems') },
  { key: 'police', label: 'Polizei', matches: (t) => t.org === 'police' && !hasRole(t, 'RIOT') },
  { key: 'riot', label: 'Bereitschaftspolizei', matches: (t) => hasRole(t, 'RIOT') },
  { key: 'thw', label: 'Katastrophenschutz', matches: byOrg('thw') },
  { key: 'water', label: 'Wasser', matches: byOrg('water') },
  { key: 'mountain', label: 'Bergrettung', matches: byOrg('mountain') },
  { key: 'sea', label: 'Seenotrettung', matches: byOrg('sea') },
]

export const isAirborne = (type?: VehicleType) => type?.capabilities.air === true

export type Availability = 'free' | 'busy'

/** Frei, in einem anderen Einsatz gebunden oder (undefined) für diesen Einsatz nicht oder schon alarmiert. */
export function availability(vehicle: Vehicle, missionId: number): Availability | undefined {
  if (vehicle.offDuty) return undefined
  if (!vehicle.missionId) return vehicle.status === 1 || vehicle.status === 2 ? 'free' : undefined
  if (vehicle.nextMissionIds.includes(missionId)) return undefined
  return vehicle.missionId !== missionId && (vehicle.status === 3 || vehicle.status === 4) ? 'busy' : undefined
}

/** Ohne bekannte Strecke bleibt das Fahrzeug sichtbar, die Tabelle nennt dann den Grund. */
export function withinDistance(time: TravelTime | undefined, maxKm: number): boolean {
  return !time || maxKm === 0 || time.meters <= maxKm * 1000
}

/** Prüft die vom Spieler gewählte größte Entfernung, getrennt für Boden- und Luftfahrzeuge. */
export function inRange(type: VehicleType | undefined, time: TravelTime | undefined, settings: PlayerSettings): boolean {
  return withinDistance(time, isAirborne(type) ? settings.maxAirDistanceKm : settings.maxDistanceKm)
}

/** Ausbildungen, die auch mit den anfahrenden Kräften noch fehlen. */
export function neededTrainings(mission: Mission, trainings: Training[]): Training[] {
  const labels = new Set(mission.withEnroute.filter((r) => r.category === 'Ausbildungen' && r.present < r.required).map((r) => r.label))
  return trainings.filter((t) => labels.has(t.name))
}

/** Fahrzeug- oder Ausrüstungstypen, die eine auch mit den anfahrenden Kräften noch offene Anforderung erfüllen helfen. */
export function neededTypes(mission: Mission, helpful: number[][] = mission.helpfulTypes): Set<number> {
  return new Set(mission.withEnroute.flatMap((r, i) => (r.present < r.required ? (helpful[i] ?? []) : [])))
}
