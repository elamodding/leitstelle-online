import type { Vehicle, VehicleType } from './types'

/** Fährt dieses Fahrzeug wahlweise mit oder ohne Drohne? */
export const droneChoice = (type: Pick<VehicleType, 'capabilities'> | undefined) => !!type?.capabilities.droneSeats

/** Das Fahrzeug, wie es gerade zusammengestellt ist. Rechnet wie der Server in `VehicleType.fitted`. */
export function fittedType(type: VehicleType, vehicle: Pick<Vehicle, 'drone'>): VehicleType
export function fittedType(type: VehicleType | undefined, vehicle: Pick<Vehicle, 'drone'>): VehicleType | undefined
export function fittedType(type: VehicleType | undefined, vehicle: Pick<Vehicle, 'drone'>): VehicleType | undefined {
  if (!type || !droneChoice(type)) return type
  const drone = vehicle.drone !== false
  const seats = drone ? Math.min(type.maxCrew, type.capabilities.droneSeats!) : type.maxCrew
  return {
    ...type,
    minCrew: Math.min(type.minCrew, seats),
    maxCrew: seats,
    capabilities: { ...type.capabilities, roles: type.capabilities.roles?.filter((r) => r !== (drone ? 'MTF' : 'DROHNE')) },
    requiredTrainings: drone ? type.requiredTrainings : type.requiredTrainings.filter((n) => n.key !== 'drohne'),
  }
}
