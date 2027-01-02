import { describe, expect, it } from 'vitest'
import { allGaps, orderStations, stationNeeds, type StaffingData } from '@/lib/staffing'
import { lacksCrew } from '@/lib/staff'
import type { Building, BuildingType, Member, Training, Vehicle, VehicleType } from '@/lib/types'

const station = (id: number, more: Partial<Building> = {}) => ({ id, name: `Wache ${id}`, typeId: 1, slots: 4, personnelCapacity: 20, volunteer: false, ...more }) as Building
const member = (id: number, buildingId: number, vehicleId: number | undefined, trainings: string[] = [], course?: string) => ({ id, buildingId, vehicleId, trainings, course }) as Member
const vehicle = (id: number, buildingId: number, typeId: number, more: Partial<Vehicle> = {}) => ({ id, buildingId, typeId, callsign: `Florian ${id}`, outOfService: false, doctorPickup: false, ...more }) as Vehicle
const engine = { id: 1, org: 'fire', shortName: 'LF', minCrew: 6, maxCrew: 9, requiredTrainings: [], capabilities: {} } as unknown as VehicleType
const crane = { id: 2, org: 'fire', shortName: 'KW', minCrew: 2, maxCrew: 3, requiredTrainings: [{ key: 'kran', count: 1 }], capabilities: {} } as unknown as VehicleType
const trailer = { id: 3, org: 'fire', shortName: 'Anh', minCrew: 0, maxCrew: 0, requiredTrainings: [], capabilities: {} } as unknown as VehicleType

const data = (buildings: Building[], vehicles: Vehicle[], members: Member[]): StaffingData => ({
  buildings, members, vehiclesOf: (id) => vehicles.filter((v) => v.buildingId === id), minBreathing: 4,
  buildingType: () => ({ org: 'fire' }) as BuildingType, vehicleType: (id) => [engine, crane, trailer].find((t) => t.id === id),
  trainings: [{ key: 'kran', name: 'Kranführer' }, { key: 'agt', name: 'Atemschutz' }] as Training[],
})

describe('Besatzung', () => {
  it('lässt beim Abholen des Notarztes dessen Platz frei', () => {
    const nef = { minCrew: 2, maxCrew: 2, requiredTrainings: [{ key: 'notarzt', count: 1 }], capabilities: {} } as unknown as VehicleType
    const car = (crew: number, doctorPickup: boolean, trainings: Record<string, number>) => vehicle(1, 1, 9, { crew, doctorPickup, trainings })
    expect(lacksCrew(car(1, true, { notfallsanitaeter: 1 }), nef, [])).toBe(false)
    expect(lacksCrew(car(1, false, { notarzt: 1 }), nef, [])).toBe(true)
    expect(lacksCrew(car(1, true, { notarzt: 1 }), nef, [])).toBe(true)
    expect(lacksCrew(car(2, false, { notarzt: 1 }), nef, [])).toBe(false)
  })
})

describe('Wachenübersicht', () => {
  it('zählt fehlende Leute und Ausbildungen je Wache und Fahrzeug', () => {
    const [s] = stationNeeds(data([station(1)], [vehicle(1, 1, 1), vehicle(2, 1, 2), vehicle(3, 1, 3)],
      [member(1, 1, 1), member(2, 1, 1), member(3, 1, 2, [], 'kran'), member(4, 1, undefined)]), false)
    expect(s).toMatchObject({ have: 4, needed: 8, missing: 4, free: 1, inCourse: 1, state: 'people', tooSmall: false })
    expect(s!.gaps).toEqual([{ key: 'kran', name: 'Kranführer', missing: 1, learning: 1 }])
    expect(s!.vehicles.map((v) => [v.assigned, v.needed, v.gaps.length])).toEqual([[2, 6, 0], [1, 2, 1]])
  })

  it('verlangt bei Freiwilligen Atemschutz und kennt keine festen Besatzungen', () => {
    const people = Array.from({ length: 6 }, (_, i) => member(i + 1, 1, undefined, i < 3 ? ['agt'] : []))
    const [s] = stationNeeds(data([station(1, { volunteer: true })], [vehicle(1, 1, 1)], people), false)
    expect(s).toMatchObject({ missing: 0, free: 0, state: 'training' })
    expect(s!.gaps).toMatchObject([{ key: 'agt', missing: 1 }])
    expect(s!.vehicles[0]!.assigned).toBeUndefined()
  })

  it('lässt Reserve und außer Dienst weg, auf Wunsch zählt die Reserve mit', () => {
    const input = data([station(1, { personnelCapacity: 5 })], [vehicle(1, 1, 1, { reserve: true }), vehicle(2, 1, 1, { outOfService: true })], [])
    expect(stationNeeds(input, false)[0]).toMatchObject({ needed: 0, state: 'full' })
    expect(stationNeeds(input, true)[0]).toMatchObject({ needed: 6, missing: 6, tooSmall: true })
  })

  it('fasst Ausbildungen zusammen und sortiert', () => {
    const list = stationNeeds(data([station(1), station(2), station(3, { personnelCapacity: 0 })], [vehicle(1, 1, 2), vehicle(2, 2, 2), vehicle(3, 2, 1)], [member(1, 1, 1), member(2, 1, 1)]), false)
    expect(allGaps(list)).toMatchObject([{ key: 'kran', missing: 2 }])
    expect(orderStations(list, 'missing').map((s) => s.id)).toEqual([2, 1])
    expect(orderStations(list, 'name').map((s) => s.id)).toEqual([1, 2])
  })
})
