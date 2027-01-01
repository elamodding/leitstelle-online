import { describe, expect, it } from 'vitest'
import { centerOf, centersOf, standInOf } from '@/lib/dispatchers'
import type { Building } from '@/lib/types'

const building = (id: number, lon: number, extra: Partial<Building> = {}) => ({ id, userId: 1, lat: 50, lon, constructions: [], ...extra }) as unknown as Building
const center = (id: number, lon: number, people: number, trainedAt = '2026-01-01T00:00:00Z') => building(id, lon, { control: { kind: 'ILS', dispatchers: Array(people).fill({ trainedAt }) } as unknown as Building['control'] })

describe('Zuständige Leitstelle', () => {
  const near = center(1, 8.1, 0)
  const far = center(2, 9, 1)
  const station = building(5, 8)

  it('ist ohne Festlegung sofort die nächste, auch eine neue ohne Disponenten', () => {
    expect(centerOf(station, [far])?.id).toBe(2)
    expect(centerOf(station, [near, far])?.id).toBe(1)
    expect(centerOf(station, [])).toBeUndefined()
  })
  it('wird vertreten, bis dort jemand fertig ausgebildet ist', () => {
    const now = Date.parse('2026-06-01T00:00:00Z')
    const learning = center(1, 8.1, 1, '2026-07-01T00:00:00Z')
    expect(standInOf(station, [near, far], now)?.id).toBe(2)
    expect(standInOf(station, [learning, far], now)?.id).toBe(2)
    expect(standInOf(station, [learning, far], Date.parse('2026-07-02T00:00:00Z'))).toBeUndefined()
    expect(standInOf(station, [near, center(3, 8.5, 1), far], now)?.id).toBe(3)
    expect(standInOf(station, [near], now)).toBeUndefined()
    expect(standInOf({ ...station, centerId: 1 }, [near, far], now)).toBeUndefined()
  })
  it('ist sonst die gewählte, solange es sie gibt', () => {
    expect(centerOf({ ...station, centerId: 1 }, [near, far])?.id).toBe(1)
    expect(centerOf({ ...station, centerId: 99 }, [near, far])?.id).toBe(1)
  })
  it('zählt nur eigene, fertige Leitstellen', () => {
    const foreign = { ...far, id: 3, userId: 2 }
    const site = { ...far, id: 4, constructions: [{ kind: 'BUILDING' }] } as unknown as Building
    expect(centersOf([near, foreign, site, station], 1).map((c) => c.id)).toEqual([1])
  })
})
