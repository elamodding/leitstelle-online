import { ORG_KEYS, ORGS } from './orgs'
import type { Mission, PlayerSettings, Training, TravelTime, Vehicle, VehicleType } from './types'

export const DISTANCES = [1, 5, 10, 20, 40, 50, 100, 200, 250]
/** Der letzte Wert zeigt alle Fahrzeuge im erlaubten Umkreis, auch wenn die Straße dorthin länger ist. */
export const ALL = DISTANCES[DISTANCES.length - 1]!

export interface VehicleTab {
  key: string
  label: string
  matches: (type: VehicleType) => boolean
}

const hasRole = (type: VehicleType, role: string) => type.capabilities.roles?.includes(role) ?? false
const byOrg = (org: string) => (type: VehicleType) => type.org === org

/** Organisationen, die sich mehrere Reiter teilen. */
const SPLIT = new Set<string>(['fire', 'police'])
const orgTab = (key: string): VehicleTab => ({ key, label: ORGS[key as keyof typeof ORGS].name, matches: byOrg(key) })

/** Reiter über den freien Fahrzeugen. */
export const VEHICLE_TABS: VehicleTab[] = [
  { key: 'all', label: 'Alle', matches: () => true },
  { key: 'lf', label: 'LF', matches: (t) => hasRole(t, 'LF') },
  { key: 'fire', label: 'FW Andere', matches: (t) => t.org === 'fire' && !hasRole(t, 'LF') },
  orgTab('ems'),
  { key: 'police', label: 'Landespolizei', matches: (t) => t.org === 'police' && !hasRole(t, 'RIOT') },
  { key: 'riot', label: 'Bereitschaftspolizei', matches: (t) => hasRole(t, 'RIOT') },
  ...ORG_KEYS.filter((key) => key !== 'ems' && !SPLIT.has(key)).map(orgTab),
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

/** Luftfahrzeuge, THW und Bundeswehr helfen bundesweit. */
export const isNationwide = (type?: VehicleType) => isAirborne(type) || (!!type && !!ORGS[type.org]?.nationwide)

/** Ohne bekannte Strecke bleibt das Fahrzeug sichtbar, die Tabelle nennt dann den Grund. */
export function withinDistance(time: TravelTime | undefined, maxKm: number): boolean {
  return !time || maxKm >= ALL || time.meters <= maxKm * 1000
}

/** Prüft die vom Spieler gewählte größte Entfernung. Luftfahrzeuge, THW und Bundeswehr kommen von überall. */
export function inRange(type: VehicleType | undefined, time: TravelTime | undefined, settings: PlayerSettings): boolean {
  return isNationwide(type) || withinDistance(time, settings.maxDistanceKm)
}

type Point = { lat: number; lon: number }

/** Luftlinie in Metern, wie sie auch der Server rechnet. */
export function airlineMeters(a: Point, b: Point): number {
  const north = (b.lat - a.lat) * 111_320
  const east = (b.lon - a.lon) * 111_320 * Math.cos((((a.lat + b.lat) / 2) * Math.PI) / 180)
  return Math.hypot(north, east)
}

/** Nimmt der Server eine Alarmierung über diese Entfernung an? */
export const inReach = (type: VehicleType | undefined, from: Point, to: Point, maxRoadKm: number) =>
  isNationwide(type) || airlineMeters(from, to) <= maxRoadKm * 1000

/** Ausbildungen, die auch mit den anfahrenden Kräften noch fehlen. */
export function neededTrainings(mission: Mission, trainings: Training[]): Training[] {
  const labels = new Set(mission.withEnroute.filter((r) => r.category === 'Ausbildungen' && r.present < r.required).map((r) => r.label))
  return trainings.filter((t) => labels.has(t.name))
}

/** Fahrzeug- oder Ausrüstungstypen, die eine auch mit den anfahrenden Kräften noch offene Anforderung erfüllen helfen. */
export function neededTypes(mission: Mission, helpful: number[][] = mission.helpfulTypes): Set<number> {
  return new Set(mission.withEnroute.flatMap((r, i) => (r.present < r.required ? (helpful[i] ?? []) : [])))
}

/** Freie Partner fest gekoppelter Fahrzeuge, die noch nicht dabei sind. Eine Reserve bleibt stehen. */
export function partnersOf(wanted: Vehicle[], candidates: Vehicle[], missionId: number): Vehicle[] {
  const ids = new Set(wanted.map((v) => v.id))
  const partners = new Set(wanted.map((v) => v.partnerId))
  return candidates.filter((v) => partners.has(v.id) && !ids.has(v.id) && !v.reserve && availability(v, missionId) === 'free')
}
