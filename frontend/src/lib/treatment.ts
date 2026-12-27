import type { Mission, Vehicle, VehicleType } from './types'

export const postReady = (vehicle: Pick<Vehicle, 'postAt'>, now: number) => !!vehicle.postAt && Date.parse(vehicle.postAt) <= now

/** Mit aufgebautem Behandlungsplatz versorgt es dort mehrere Patienten. Rechnet wie der Server in `Catalog.typeOf`. */
export function treatingType(type: VehicleType | undefined, vehicle: Pick<Vehicle, 'postAt'>, now: number): VehicleType | undefined {
  const places = type?.capabilities.treatmentPlaces
  if (!type || !places || !postReady(vehicle, now)) return type
  return { ...type, capabilities: { ...type.capabilities, persons: places, roles: [...new Set([...(type.capabilities.roles ?? []), 'RTW'])] } }
}

/** Lohnt sich hier ein Behandlungsplatz? Der Server prüft dasselbe. */
export const postWorthwhile = (mission: Pick<Mission, 'major' | 'global' | 'persons'>, min: number) =>
  mission.major || mission.global || mission.persons.filter((p) => p.kind === 'PATIENT').length >= min

/** Belegte Plätze: Übergebene und die, die seine Besatzung gerade versorgt. */
export const postTaken = (mission: Pick<Mission, 'persons'>, vehicleId: number) =>
  mission.persons.filter((p) => (p.postId === vehicleId && p.state === 'ADMITTED') || (p.vehicleId === vehicleId && p.state === 'TREATING')).length
