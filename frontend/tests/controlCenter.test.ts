import { describe, expect, it } from 'vitest'
import { blocked, isCenter, missionRadius } from '@/lib/construction'
import type { Building, BuildingExtension, BuildingType } from '@/lib/types'

const ils = { key: 'ils', name: 'ILS', requires: [], bays: [], controlCenter: true, slots: 0, minBeds: 0, perBuildings: 0 } as unknown as BuildingExtension
const fire = { id: 1, capacity: {}, extensions: [ils] } as unknown as BuildingType
const building = (id: number, typeId: number, more: Partial<Building> = {}) =>
  ({ id, typeId, name: `Haus ${id}`, extensions: [], constructions: [], beds: 0, volunteer: false, ...more }) as unknown as Building

describe('Leitstelle in der Wache', () => {
  it('gibt es nur hauptamtlich und nur einmal je Spieler', () => {
    const station = building(1, 1)
    expect(blocked(ils, station, fire, [station])).toBeUndefined()
    expect(blocked(ils, building(1, 1, { volunteer: true }), fire, [])).toBe('Nur mit hauptamtlicher Besetzung')
    expect(blocked(ils, station, fire, [station, building(2, 2), building(3, 1, { extensions: ['ils'] })]), 'beliebig viele').toBeUndefined()
  })
  it('zählt schon während der Bauzeit', () => {
    const busy = building(1, 1, { constructions: [{ kind: 'EXTENSION', key: 'ils' }] as unknown as Building['constructions'] })
    expect(isCenter(busy, fire)).toBe(true)
    expect(isCenter(building(1, 1), fire)).toBe(false)
  })
})

describe('Einsatzgebiet', () => {
  it('wächst mit den fertigen Erweiterungen', () => {
    const thw = { id: 3, baseSlots: 1, capacity: {}, extensions: [{ key: 'a', extraRadius: 7000 }, { key: 'b', extraRadius: 10000 }] } as unknown as BuildingType
    const limits = { missionRadius: 3000, terrainRadius: 10000 }
    expect(missionRadius(thw, undefined, limits)).toBe(3000)
    expect(missionRadius(thw, building(1, 3, { extensions: ['a'] }), limits)).toBe(10000)
    expect(missionRadius({ ...thw, baseSlots: 0 }, building(1, 3), limits)).toBe(0)
  })
})
