import { describe, expect, it } from 'vitest'
import { choicesFor, fromReading, newLine, totalOf, wishOf } from '../src/lib/takeover'
import type { BuildingType, EquipmentType, StationReading, VehicleType } from '../src/lib/types'

const reading: StationReading = {
  name: 'FF Musterdorf', type: 'feuerwache', staffing: 'VOLUNTEER', address: 'Dorfstraße 4, 04741 Musterdorf',
  lines: [{ text: '11/18-01 - MZF', key: 'mzf', count: 1, sure: true }, { text: '11/44-01 - LF 16', key: 'lf-16', count: 1, sure: false }, { text: 'Sonderwagen', count: 1, sure: false } as StationReading['lines'][number]],
}

describe('Echte Wache übernehmen', () => {
  it('zählt gleiche Fahrzeuge zusammen und lässt Unbekanntes weg', () => {
    const t = fromReading('Liste', reading)
    t.lines.push({ ...newLine(), key: 'mzf', count: 2 })
    const wish = wishOf(t)
    expect(wish.items).toEqual([{ key: 'mzf', count: 3 }, { key: 'lf-16', count: 1 }])
    expect(totalOf(wish)).toBe(4)
    expect(wish).toMatchObject({ type: 'feuerwache', volunteer: true, kind: undefined })
  })
  it('gibt eine eigene Art der Wache weiter', () => {
    expect(wishOf({ ...fromReading('Liste', reading), staffing: 'werkfeuerwehr' })).toMatchObject({ volunteer: false, kind: 'werkfeuerwehr' })
    expect(wishOf({ ...fromReading('Liste', reading), staffing: 'PROFESSIONAL' }).kind).toBeUndefined()
  })
  it('behält beim Wechsel des Gebäudes den Namen und verwirft leere Anzahlen', () => {
    const before = { ...fromReading('Liste', reading), name: 'Meine Wache', keep: 5000 }
    const t = fromReading('Liste', { ...reading, type: 'rettungswache' }, before)
    expect(t).toMatchObject({ name: 'Meine Wache', keep: 5000, type: 'rettungswache' })
    t.lines[0].count = '' as unknown as number
    expect(wishOf(t).items).toEqual([{ key: 'lf-16', count: 1 }])
  })
  it('bietet nur an, was es in diesem Gebäude gibt', () => {
    const vehicle = (key: string, building: string, active = true) => ({ key, name: key, shortName: key, active, allowedBuildings: [building], capabilities: { category: 'Löschfahrzeuge' } }) as unknown as VehicleType
    const trailer = { key: 'anh', name: 'Anh', shortName: 'Anh', active: true, kind: 'TRAILER', allowedBuildings: ['feuerwache'] } as unknown as EquipmentType
    const groups = choicesFor({ key: 'feuerwache' } as BuildingType, [vehicle('lf', 'feuerwache'), vehicle('rtw', 'rettungswache'), vehicle('alt', 'feuerwache', false)], [trailer])
    expect(groups.flatMap((g) => g.types.map((t) => t.key))).toEqual(['lf', 'anh'])
    expect(groups.at(-1)?.name).toBe('Anhänger')
  })
})
