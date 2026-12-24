import { describe, expect, it } from 'vitest'
import { blocked } from '@/lib/construction'
import { formatDuration, formatSpan } from '@/lib/format'
import type { Building, BuildingExtension, BuildingType } from '@/lib/types'

const large = { key: 'gross', name: 'Großkrankenhaus', requires: [] as string[], minBeds: 0, perBuildings: 5 } as unknown as BuildingExtension
const type = { extensions: [large] } as unknown as BuildingType
const house = (id: number, extra = {}) => ({ id, typeId: 6, beds: 8, extensions: [], constructions: [], ...extra }) as unknown as Building

describe('Ausbau des Krankenhauses', () => {
  it('allows one large hospital per five finished ones', () => {
    const four = [1, 2, 3, 4].map((id) => house(id))
    expect(blocked(large, four[0], type, four)).toBe('Eines je 5 fertige Gebäude dieser Art. Du hast 4, ausgebaut: 0')
    const unfinished = house(5, { constructions: [{ kind: 'BUILDING' }] })
    expect(blocked(large, four[0], type, [...four, unfinished, house(6, { typeId: 7 }), house(7, { allianceId: 1 })])).toBeDefined()
    expect(blocked(large, four[0], type, [...four, house(5)])).toBeUndefined()
    expect(blocked(large, four[0], type, [...four, house(5, { constructions: [{ kind: 'EXTENSION', key: 'gross' }] })])).toBeDefined()
  })

  it('counts down in days and hours, then to the second', () => {
    expect([604_799, 86_400, 86_399].map(formatDuration)).toEqual(['6 Tage 23 Std.', '1 Tag', '23 Std. 59 Min. 59 Sek.'])
  })

  it('formats spans of several days', () => {
    expect([86_400, 604_800, 93_600].map(formatSpan)).toEqual(['1 Tag', '7 Tage', '1 Tag 2 Std.'])
  })
})
