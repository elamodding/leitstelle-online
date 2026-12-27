import { describe, expect, it } from 'vitest'
import { blockedBy, matchOf } from '@/lib/build'
import type { BuildingType, EquipmentType, VehicleType } from '@/lib/types'

const type = (id: number, key: string, name: string, capacity = {}, extensions: { name: string }[] = []) =>
  ({ id, key, name, capacity: { minBuildings: 0, maxPerPlayer: 0, ...capacity }, extensions }) as unknown as BuildingType

describe('Baufenster', () => {
  const kaserne = type(1, 'kaserne', 'Kaserne')
  const types = [kaserne, type(2, 'bwk', 'Bundeswehrkrankenhaus', { needs: 'kaserne' }), type(3, 'balm', 'Kontrollstelle', { minBuildings: 2 }), type(4, 'zentrum', 'Zentrum', { maxPerPlayer: 1 })]
  it('nennt, was zum Bauen noch fehlt', () => {
    expect(blockedBy(types[1]!, [{ typeId: 1, finished: false }], types)).toBe('Braucht zuerst: Kaserne')
    expect(blockedBy(types[1]!, [{ typeId: 1, finished: true }], types)).toBe('')
    expect(blockedBy(types[2]!, [{ typeId: 1, finished: true }], types)).toContain('Ab 2')
    expect(blockedBy(types[3]!, [{ typeId: 4, finished: false }], types)).toBe('Schon gebaut')
  })
  it('lässt eine Startwache nur als allererstes Gebäude früher zu', () => {
    const zoll = type(6, 'zollamt', 'Zollamt', { minBuildings: 2, firstStation: true })
    expect(blockedBy(zoll, [], types)).toBe('')
    expect(blockedBy(zoll, [{ typeId: 1, finished: false }], types)).toContain('Ab 2')
  })
  it('findet Gebäude über Name, Organisation, Fahrzeuge und Erweiterungen', () => {
    const hof = type(5, 'betriebshof', 'Betriebshof', {}, [{ name: 'Bergekran' }])
    const vehicles = [{ key: 'asw', name: 'Abschleppwagen', shortName: 'ASW', active: true, allowedBuildings: ['betriebshof'] }] as unknown as VehicleType[]
    const match = (text: string) => matchOf(hof, 'Abschleppdienst', text, vehicles, [] as EquipmentType[])
    expect(match('')).toBe('')
    expect(match('abschleppdienst hof')).toBe('')
    expect(match('asw')).toBe('Abschleppwagen')
    expect(match('betriebshof abschleppwagen')).toBe('Abschleppwagen')
    expect(match('kran')).toBe('Bergekran')
    expect(match('Pumpe')).toBeUndefined()
  })
})
