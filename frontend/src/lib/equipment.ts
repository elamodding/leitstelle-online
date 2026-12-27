import { fittedType } from './drone'
import { isHome } from './courses'
import type { Bay, Building, BuildingExtension, BuildingType, EquipmentType, Vehicle, VehicleType } from './types'

export const KIND_NAMES: Record<EquipmentType['kind'], string> = { TRAILER: 'Anhänger', CONTAINER: 'Abrollbehälter', MODULE: 'Rollcontainer' }

const builtExtensions = (building: Building, type?: BuildingType): BuildingExtension[] =>
  type?.extensions.filter((e) => building.extensions.includes(e.key)) ?? []

/** Plätze aus Erweiterungen, die nur bestimmte Fahrzeuge und Ausrüstung aufnehmen. */
export const baysOf = (building: Building, type?: BuildingType): Bay[] => builtExtensions(building, type).flatMap((e) => e.bays)
export const storageOf = (building: Building, type?: BuildingType) => builtExtensions(building, type).reduce((sum, e) => sum + e.storage, 0)

/** Erweiterungen, von denen es für dieses Fahrzeug oder diese Ausrüstung eine braucht. Leer, wenn es schon geht. */
export function lockedBy(key: string, building: Building, type?: BuildingType): BuildingExtension[] {
  const needed = type?.extensions.filter((e) => e.unlocks.includes(key)) ?? []
  return needed.some((e) => building.extensions.includes(e.key)) ? [] : needed
}

/** So viele Stellplätze nehmen auch Anhänger und Abrollbehälter auf. */
export const flexibleSlots = (building: Building, type?: BuildingType): number =>
  builtExtensions(building, type).reduce((sum, e) => sum + (e.flexible ? e.slots : 0), 0)

/** Abrollbehälter brauchen immer einen eigenen Platz, Anhänger nur in Gebäuden, die welche dafür haben. */
export const needsBay = (item: EquipmentType, type?: BuildingType): boolean => item.kind === 'CONTAINER'
  || (item.kind === 'TRAILER' && !!type?.extensions.some((e) => e.bays.some((b) => b.types.includes(item.key))))

/** Fahrzeug auf der Wache, das diesen Anhänger noch ziehen kann. */
export const freeTowVehicle = (item: EquipmentType, vehicles: Vehicle[], building: Building, types: ReadonlyMap<number, VehicleType>, equipment: ReadonlyMap<number, EquipmentType>) =>
  vehicles.find((v) => {
    const carrier = types.get(v.typeId)
    const loaded = building.equipment.filter((e) => e.vehicleId === v.id).map((e) => equipment.get(e.typeId)).filter((t): t is EquipmentType => !!t)
    return isHome(v) && !!carrier && !loadProblem(item, carrier, loaded)
  })

/**
 * Wie viele allgemeine Stellplätze belegt sind, wenn alle möglichst auf ihren eigenen Plätzen stehen.
 * Gleiche Regeln wie auf dem Server. Unendlich, wenn Anhänger oder Abrollbehälter keinen Platz finden.
 *
 * @param flexible so viele allgemeine Stellplätze nehmen auch Ausrüstung
 */
export function generalSlotsNeeded(bays: Bay[], vehicles: string[], equipment: string[], flexible = 0): number {
  const places = bays.flatMap((b) => Array.from({ length: b.count }, () => b.types))
  const taken: (string | undefined)[] = places.map(() => undefined)
  function place(key: string, tried: Set<number>): boolean {
    for (const [i, types] of places.entries()) {
      if (tried.has(i) || !types.includes(key)) continue
      tried.add(i)
      const other = taken[i]
      if (other === undefined || place(other, tried)) {
        taken[i] = key
        return true
      }
    }
    return false
  }
  const loose = equipment.filter((key) => !place(key, new Set())).length
  if (loose > flexible) return Infinity
  return loose + vehicles.filter((key) => !place(key, new Set())).length
}

/** Reichen Kräfte und Ausbildungen im Fahrzeug, damit die Ausrüstung etwas bringt? */
export const usable = (type: EquipmentType, vehicle: Vehicle) =>
  vehicle.crew >= type.minCrew && type.requiredTrainings.every((n) => (vehicle.trainings[n.key] ?? 0) >= n.count)

/** Funktionen, die diese Besatzung mit der Ausrüstung übernimmt. Fehlt nur die Ausbildung, bleiben die einfachen. */
export const rolesFrom = (type: EquipmentType, vehicle: Vehicle): string[] =>
  (usable(type, vehicle) ? type.capabilities.roles : vehicle.crew >= type.minCrew ? type.capabilities.untrainedRoles : undefined) ?? []

/** Fahrzeugtyp, mit oder ohne Drohne, samt den Funktionen der verladenen Ausrüstung, die seine Besatzung bedienen kann. */
export function equippedType(base: VehicleType | undefined, vehicle: Vehicle, equipment: ReadonlyMap<number, EquipmentType>): VehicleType | undefined {
  const type = fittedType(base, vehicle)
  if (!type || !vehicle.equipment.length) return type
  const added = vehicle.equipment.map((id) => equipment.get(id)).flatMap((e) => (e ? rolesFrom(e, vehicle) : []))
  if (!added.length) return type
  const roles = new Set([...(type.capabilities.roles ?? []), ...added])
  return { ...type, capabilities: { ...type.capabilities, roles: [...roles] } }
}

/** Abrollbehälter, die frei auf der Wache stehen und auf dieses Fahrzeug passen. */
export const storedContainers = (building: Building, carrier: VehicleType, equipment: ReadonlyMap<number, EquipmentType>) =>
  building.equipment.flatMap((item) => {
    const type = equipment.get(item.typeId)
    return type?.kind === 'CONTAINER' && !item.vehicleId && !item.dropped && type.carriers.includes(carrier.key) ? [{ item, type }] : []
  })

/** Warum sich die Ausrüstung nicht auf dieses Fahrzeug verladen lässt. Leer, wenn es geht. */
export function loadProblem(item: EquipmentType, carrier: VehicleType, loaded: EquipmentType[]): string {
  if (![carrier.key, ...loaded.map((l) => l.key)].some((key) => item.carriers.includes(key))) return 'passt nicht'
  if (item.kind !== 'MODULE') {
    return loaded.some((l) => l.kind === item.kind) ? `hat schon einen ${item.kind === 'TRAILER' ? 'Anhänger' : 'Abrollbehälter'}` : ''
  }
  const space = [carrier, ...loaded.filter((l) => l.kind === 'CONTAINER')].reduce((sum, t) => sum + (t.capabilities.load ?? 0), 0)
  const used = loaded.filter((l) => l.kind === 'MODULE').reduce((sum, l) => sum + l.size, 0)
  return space - used < item.size ? 'Ladefläche zu klein' : ''
}
