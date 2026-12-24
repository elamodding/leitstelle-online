import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { tourChapters } from '@/lib/tour'
import { availableStarts, startAreas, starterVehicles } from '@/lib/tutorial'
import type { BuildingType, VehicleType } from '@/lib/types'

const seed = <T>(name: string) => JSON.parse(readFileSync(`../seed/${name}.json`, 'utf8')) as T[]
const types = seed<BuildingType>('building-types').map((t) => ({
  ...t, active: true, capacity: { ...t.capacity, minBuildings: t.capacity.minBuildings ?? 0, startAreas: t.capacity.startAreas ?? [] },
  extensions: t.extensions.map((e) => ({ ...e, unlocks: e.unlocks ?? [] })),
}))
const vehicles = seed<VehicleType>('vehicle-types').map((v) => ({ ...v, active: true }))
const type = (key: string) => types.find((t) => t.key === key)!

describe('Einstieg', () => {
  it('bietet vier Organisationen an, solange sie von Anfang an baubar sind', () => {
    expect(availableStarts(types).map((s) => s.option.org)).toEqual(['fire', 'police', 'thw', 'ems'])
    const locked = types.map((t) => (t.key === 'thw-ortsverband' ? { ...t, capacity: { ...t.capacity, minBuildings: 3 } } : t))
    expect(availableStarts(locked).map((s) => s.option.org)).toEqual(['fire', 'police', 'ems'])
  })

  it('lässt nur bei der Feuerwehr zwischen Fahrzeugen wählen', () => {
    expect(starterVehicles(type('rettungswache'), vehicles).map((v) => v.key)).toEqual(['rtw'])
    expect(starterVehicles(type('polizeirevier'), vehicles).map((v) => v.key)).toEqual(['fustw'])
    const fire = starterVehicles(type('feuerwache'), vehicles)
    expect(fire).toHaveLength(18)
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
