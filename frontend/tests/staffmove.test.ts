import { describe, expect, it } from 'vitest'
import { moveProblem, moveTargets, passengerSeats } from '@/lib/staffMove'
import type { Building, BuildingType, Vehicle, VehicleType } from '@/lib/types'

const type = (maxCrew: number, air = false) => ({ id: 1, maxCrew, capabilities: { air } }) as unknown as VehicleType
const station = (id: number, over: Partial<Building> = {}) => ({ id, userId: 7, typeId: 1, personnel: 10, personnelCapacity: 12, constructions: [], ...over }) as unknown as Building
const types = new Map([[1, { org: 'fire' }], [2, { org: 'police' }]]) as unknown as Map<number, BuildingType>
const truck = { id: 5, typeId: 1 } as Vehicle
const person = (id: number, vehicleId?: number) => ({ id, vehicleId })

describe('Personal verlegen', () => {
  it('lässt einen Platz für die Person am Steuer', () => {
    expect(passengerSeats(type(9))).toBe(8)
    expect(passengerSeats(type(1))).toBe(0)
    expect(passengerSeats(type(4, true))).toBe(0)
  })

  it('bietet nur eigene fertige Wachen derselben Organisation an', () => {
    const all = [station(1), station(2), station(3, { typeId: 2 }), station(4, { userId: 8 }), station(5, { allianceId: 1 }),
      station(6, { constructions: [{ id: 1, kind: 'BUILDING', startedAt: '', endsAt: '' }] })]
    expect(moveTargets(all[0], all, types, 7).map((b) => b.id)).toEqual([2])
  })

  it('nennt, was noch fehlt', () => {
    const kinds = new Map([[1, type(3)]])
    const members = [person(1), person(2, 9), person(3), person(4)]
    expect(moveProblem([], members, station(2), truck, kinds)).toContain('Wähle unten')
    expect(moveProblem([person(1)], members, undefined, truck, kinds)).toBe('Wähle die neue Wache.')
    expect(moveProblem([person(1), person(3), person(4)], members, station(2), truck, kinds)).toBe('Dort ist nur noch Platz für 2.')
    expect(moveProblem([person(1), person(3), person(4)], members, station(2, { personnel: 0 }), truck, kinds)).toContain('nur Platz für 2')
    expect(moveProblem([person(1), person(3)], [person(1), person(2, 9), person(3)], station(2), truck, kinds)).toContain('Es fehlt jemand zum Fahren')
    expect(moveProblem([person(1), person(3)], members, station(2), truck, kinds)).toBe('')
  })
})
