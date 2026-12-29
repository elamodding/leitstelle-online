import { fittedType } from './drone'
import { BREATHING, breathingNeed, countTrainings, needs, trainingName } from './staff'
import type { Building, BuildingType, Member, Org, Training, Vehicle, VehicleType } from './types'

/** Was einer Wache oder einem Fahrzeug an Ausbildungen fehlt. */
export interface Gap {
  key: string
  name: string
  missing: number
  learning: number
  /** Grundlage: für diese Leute, damit sie danach die Ausbildungen in `before` lernen können. */
  pupils?: number[]
  before?: string[]
}
export interface VehicleNeed {
  id: number
  callsign: string
  type: string
  reserve: boolean
  /** Mindestbesatzung. */
  needed: number
  /** Fest eingeteilte Leute, fehlt bei Ehrenamtlichen: Dort steigt ein, wer gerade kommt. */
  assigned?: number
  gaps: Gap[]
  /** Nötige Ausbildungen als Anzahl je Schlüssel. */
  required: Record<string, number>
}
export interface StationNeed {
  id: number
  building: Building
  org: Org
  /** Leute auf der Wache, auch wer gerade einen Lehrgang besucht. */
  have: number
  needed: number
  missing: number
  /** Eingeteilt ist nur, wer zu einem Fahrzeug gehört. */
  free: number
  inCourse: number
  gaps: Gap[]
  vehicles: VehicleNeed[]
  /** Personalplätze reichen nicht einmal für die Mindestbesatzungen. */
  tooSmall: boolean
  state: 'people' | 'training' | 'full'
}
export interface StaffingData {
  buildings: Iterable<Building>
  vehiclesOf: (buildingId: number) => Vehicle[]
  members: Member[]
  buildingType: (id: number) => BuildingType | undefined
  vehicleType: (id: number) => VehicleType | undefined
  trainings: Training[]
  /** So viele AGT braucht ein Fahrzeug einer Freiwilligen Feuerwehr. */
  minBreathing: number
}

export function gapsOf(required: Record<string, number>, members: Member[], trainings: Training[]): Gap[] {
  const present = countTrainings(members)
  return Object.entries(required).flatMap(([key, count]) => {
    const missing = count - (present[key] ?? 0)
    return missing > 0 ? [{ key, name: trainingName(key, trainings), missing, learning: members.filter((m) => m.course === key || m.followUp === key).length }] : []
  }).sort((a, b) => b.missing - a.missing || a.name.localeCompare(b.name, 'de'))
}

/**
 * Personalbedarf jeder Wache, damit alle ihre Fahrzeuge zugleich mit Mindestbesatzung ausrücken können.
 * Fahrzeuge außer Dienst zählen nicht mit, Reservefahrzeuge nur auf Wunsch.
 */
export function stationNeeds(data: StaffingData, reserve: boolean): StationNeed[] {
  const people = new Map<number, Member[]>()
  for (const member of data.members) {
    const list = people.get(member.buildingId)
    if (list) list.push(member)
    else people.set(member.buildingId, [member])
  }
  return [...data.buildings].filter((b) => b.personnelCapacity > 0 && b.slots > 0).map((building) => {
    const members = people.get(building.id) ?? []
    const total: Record<string, number> = {}
    const vehicles = data.vehiclesOf(building.id).flatMap((vehicle): VehicleNeed[] => {
      const type = fittedType(data.vehicleType(vehicle.typeId), vehicle)
      if (!type || type.minCrew < 1 || vehicle.outOfService || (vehicle.reserve && !reserve)) return []
      const crew = members.filter((m) => m.vehicleId === vehicle.id)
      const required: Record<string, number> = {}
      // Wer den Notarzt im Krankenhaus abholt, braucht keinen eigenen.
      for (const n of needs(type, building.volunteer ? {} : countTrainings(crew), vehicle.doctorPickup)) required[n.key] = (required[n.key] ?? 0) + n.count
      const breathing = building.volunteer ? breathingNeed(type, data.minBreathing) : 0
      if (breathing > (required[BREATHING] ?? 0)) required[BREATHING] = breathing
      for (const [key, count] of Object.entries(required)) total[key] = (total[key] ?? 0) + count
      return [{
        id: vehicle.id, callsign: vehicle.callsign, type: type.shortName, reserve: !!vehicle.reserve, needed: type.minCrew, required,
        assigned: building.volunteer ? undefined : crew.length, gaps: building.volunteer ? [] : gapsOf(required, crew, data.trainings),
      }]
    })
    const needed = vehicles.reduce((sum, v) => sum + v.needed, 0)
    const missing = Math.max(0, needed - members.length)
    const gaps = gapsOf(total, members, data.trainings)
    return {
      id: building.id, building, org: data.buildingType(building.typeId)?.org ?? 'fire', have: members.length, needed, missing,
      free: building.volunteer ? 0 : members.filter((m) => !m.vehicleId).length, inCourse: members.filter((m) => m.course).length,
      gaps, vehicles, tooSmall: needed > building.personnelCapacity, state: missing ? 'people' : gaps.length ? 'training' : 'full',
    }
  })
}

/** Alle fehlenden Ausbildungen über die Wachen hinweg, die häufigste zuerst. */
export function allGaps(stations: StationNeed[]): Gap[] {
  const result = new Map<string, Gap>()
  for (const gap of stations.flatMap((s) => s.gaps)) {
    const known = result.get(gap.key)
    if (known) {
      known.missing += gap.missing
      known.learning += gap.learning
    } else result.set(gap.key, { ...gap })
  }
  return [...result.values()].sort((a, b) => b.missing - a.missing || a.name.localeCompare(b.name, 'de'))
}

export type StaffingOrder = 'missing' | 'name' | 'trainings'
const sum = (gaps: Gap[]) => gaps.reduce((n, g) => n + g.missing, 0)
export function orderStations(stations: StationNeed[], order: StaffingOrder): StationNeed[] {
  const name = (a: StationNeed, b: StationNeed) => a.building.name.localeCompare(b.building.name, 'de', { numeric: true }) || a.id - b.id
  return [...stations].sort((a, b) => (order === 'missing' ? b.missing - a.missing || sum(b.gaps) - sum(a.gaps)
    : order === 'trainings' ? sum(b.gaps) - sum(a.gaps) || b.missing - a.missing : 0) || name(a, b))
}
