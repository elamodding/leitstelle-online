import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { tourChapters } from '@/lib/tour'
import { availableStarts, START_OPTIONS, startAreas, startEquipment, starterVehicles } from '@/lib/tutorial'
import type { BuildingType, EquipmentType, VehicleType } from '@/lib/types'

const seed = <T>(name: string) => JSON.parse(readFileSync(`../seed/${name}.json`, 'utf8')) as T[]
const types = seed<BuildingType>('building-types').map((t) => ({
  ...t, active: true, capacity: { ...t.capacity, minBuildings: t.capacity.minBuildings ?? 0, startEquipment: t.capacity.startEquipment ?? [], startAreas: t.capacity.startAreas ?? [] },
  extensions: t.extensions.map((e) => ({ ...e, unlocks: e.unlocks ?? [] })),
}))
const vehicles = seed<VehicleType>('vehicle-types').map((v) => ({ ...v, active: true }))
const equipment = seed<EquipmentType>('equipment-types').map((e) => ({ ...e, active: true }))
const type = (key: string) => types.find((t) => t.key === key)!

describe('Einstieg', () => {
  it('bietet alle zwölf Organisationen an, jede mit einem ersten Fahrzeug und bezahlbar', () => {
    const starts = availableStarts(types, vehicles, equipment)
    expect(starts).toHaveLength(12)
    expect(new Set(starts.map((s) => s.option.org)).size).toBe(12)
    for (const { option, type } of starts) {
      expect(type.org).toBe(option.org)
      const areas = startAreas(type, vehicles, true)
      const offered = areas.length ? areas.flatMap((a) => a.vehicles) : starterVehicles(type, vehicles)
      const price = (type.capacity.firstCost ?? type.cost) + offered[0]!.cost + startEquipment(type, equipment).reduce((sum, e) => sum + e.cost, 0)
      expect(price, option.org).toBeLessThanOrEqual(140_000)
    }
  })

  it('zeigt nur, was der Server zulässt und wo es in der Übungsstadt geht', () => {
    const locked = types.map((t) => (t.key === 'zollamt' ? { ...t, capacity: { ...t.capacity, firstStation: false } } : t))
    expect(availableStarts(locked, vehicles, equipment).map((s) => s.option.org)).not.toContain('customs')
    const without = (key: string) => vehicles.map((v) => (v.key === key ? { ...v, active: false } : v))
    expect(availableStarts(types, without('gw-wasserrettung'), equipment).map((s) => s.option.org)).not.toContain('water')
    expect(availableStarts(types, vehicles, []).map((s) => s.option.org)).not.toContain('sea')
    const practice = availableStarts(types, vehicles, equipment, true).map((s) => s.option.org)
    expect(START_OPTIONS.map((o) => o.org).filter((o) => !practice.includes(o))).toEqual(['mountain', 'sea'])
  })

  it('lässt nur bei der Feuerwehr zwischen Fahrzeugen wählen', () => {
    expect(starterVehicles(type('rettungswache'), vehicles).map((v) => v.key)).toEqual(['rtw'])
    expect(starterVehicles(type('polizeirevier'), vehicles).map((v) => v.key)).toEqual(['fustw'])
    const fire = starterVehicles(type('feuerwache'), vehicles)
    expect(fire).toHaveLength(19)
    expect(fire.every((v) => v.org === 'fire')).toBe(true)
  })

  it('gibt beim THW nur im ersten Gebäude einen Fachbereich mit Erweiterung dazu', () => {
    const first = startAreas(type('thw-ortsverband'), vehicles, true)
    expect(first).toHaveLength(7)
    expect(first.find((a) => a.key === 'wasserschaden')!.vehicles.map((v) => v.key)).toEqual(['mzgw-pumpe', 'mlw-4', 'lkw-7-lbw-wp'])
    expect(startAreas(type('thw-ortsverband'), vehicles, false).map((a) => a.key)).toEqual(['bergung'])
  })
})

describe('Rundgang', () => {
  it('beginnt mit Tipps zur gewählten Organisation', () => {
    const start = (org?: 'police' | 'thw' | 'fire') => tourChapters(org)[0]!.points
    expect(start('police')).not.toEqual(start('thw'))
    expect(start()).toEqual(start('fire'))
    expect(new Set(tourChapters().map((c) => c.key)).size).toBe(tourChapters().length)
  })
})
