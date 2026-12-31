import { isUnfinished } from './construction'
import { isAway } from './courses'
import { fittedType } from './drone'
import type { Building, BuildingType, Member, Vehicle, VehicleType } from './types'
import { isAirborne } from './vehicles'

/** Plätze neben der Person am Steuer. Im Hubschrauber wird niemand verlegt. */
export const passengerSeats = (type: VehicleType | undefined) => (!type || isAirborne(type) ? 0 : Math.max(0, type.maxCrew - 1))

/** Eigene fertige Wachen derselben Organisation, auf denen Personal arbeitet. */
export const moveTargets = (from: Building, all: Building[], types: Map<number, BuildingType>, me: number | undefined) =>
  all.filter((b) => b.id !== from.id && b.userId === me && !b.allianceId && !isUnfinished(b) && b.personnelCapacity > 0
    && types.get(b.typeId)?.org === types.get(from.typeId)?.org)

/** Was dem Verlegen noch im Weg steht. Leer, wenn es losgehen kann. */
export function moveProblem(chosen: Pick<Member, 'id'>[], members: Pick<Member, 'id' | 'vehicleId' | 'course' | 'tripVehicleId'>[], target: Building | undefined,
  vehicle: Vehicle | undefined, types: Map<number, VehicleType>): string {
  if (!chosen.length) return 'Wähle unten aus, wer die Wache wechselt.'
  if (!target) return 'Wähle die neue Wache.'
  const free = Math.max(0, target.personnelCapacity - target.personnel)
  if (chosen.length > free) return free ? `Dort ist nur noch Platz für ${free}.` : 'Dort ist kein Platz für weiteres Personal.'
  if (!vehicle) return 'Wähle das Fahrzeug.'
  const seats = passengerSeats(fittedType(types.get(vehicle.typeId), vehicle))
  if (chosen.length > seats) return `Neben der Person am Steuer ist dort nur Platz für ${seats}.`
  const ids = new Set(chosen.map((m) => m.id))
  if (!members.some((m) => !ids.has(m.id) && !isAway(m) && (!m.vehicleId || m.vehicleId === vehicle.id))) {
    return 'Es fehlt jemand zum Fahren: Lass eine Person zurück, die frei oder auf diesem Fahrzeug eingeteilt ist.'
  }
  return ''
}
