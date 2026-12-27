import { createPinia, setActivePinia } from 'pinia'
import { describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { blocked, isUnfinished, progress, remaining, skipPrice, workName } from '@/lib/construction'
import { formatSpan } from '@/lib/format'
import type { Building, BuildingExtension, BuildingType, Construction } from '@/lib/types'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { addEventListener: () => {}, cookie: '' })

const START = Date.parse('2026-12-23T12:00:00Z')
const at = (seconds: number) => new Date(START + seconds * 1000).toISOString()
const level: Construction = { id: 4, kind: 'LEVEL', startedAt: at(0), endsAt: at(600) }
const icu = { key: 'intensivstation', name: 'Intensivstation', requires: [] as string[], minBeds: 0 } as unknown as BuildingExtension
const trauma = { ...icu, key: 'unfall', name: 'Unfallchirurgie', requires: ['intensivstation'] }
const children = { ...icu, key: 'kinder', name: 'Pädiatrie', minBeds: 16 }
const hospital = { extensions: [icu, trauma, children] } as unknown as BuildingType
const building = { id: 1, level: 2, beds: 8, slots: 3, extensions: [], constructions: [level] } as unknown as Building

describe('construction', () => {
  it('shows progress and remaining time', () => {
    expect(progress(level, START + 150_000)).toBe(0.25)
    expect(progress(level, START + 900_000)).toBe(1)
    expect(progress({ ...level, endsAt: at(0) }, START)).toBe(1)
    expect(remaining(level, START + 599_100)).toBe(1)
    expect(remaining(level, START + 900_000)).toBe(0)
  })

  it('charges every started minute for skipping', () => {
    expect(skipPrice(level, START, 500)).toBe(5000)
    expect(skipPrice(level, START + 541_000, 500)).toBe(500)
    expect(skipPrice(level, START + 700_000, 500)).toBe(0)
  })

  it('names the works and knows unfinished buildings', () => {
    expect(workName(level, building)).toBe('Ausbaustufe 3')
    expect(workName({ ...level, kind: 'EXTENSION', key: 'unfall' }, building, hospital)).toBe('Unfallchirurgie')
    expect(isUnfinished(building)).toBe(false)
    expect(isUnfinished({ ...building, constructions: [{ ...level, kind: 'BUILDING' }] })).toBe(true)
  })

  it('explains what a department needs first', () => {
    expect(blocked(trauma, building, hospital)).toBe('Zuerst nötig: Intensivstation')
    expect(blocked(trauma, { ...building, extensions: ['intensivstation'] }, hospital)).toBeUndefined()
    expect(blocked(children, building, hospital)).toBe('Erst ab 16 Betten')
  })

  it('formats spans without empty parts', () => {
    expect([0, 45, 5400, 7200].map(formatSpan)).toEqual(['sofort', '45 Sek.', '1 Std. 30 Min.', '2 Std.'])
  })

  it('uses the address of the alliance for its buildings', async () => {
    const fetch = vi.fn().mockResolvedValue({ ok: true, status: 200, headers: new Headers(), text: async () => '', json: async () => ({}) })
    vi.stubGlobal('fetch', fetch)
    await api.demolish(building, 5)
    await api.demolish({ ...building, allianceId: 3 }, 5)
    expect(fetch.mock.calls.map((c) => c[0]).filter((url) => String(url).includes('fee'))).toEqual(['/api/v1/buildings/1?fee=5', '/api/v1/alliance/buildings/1?fee=5'])
  })

  it('removes a demolished building together with its vehicles', () => {
    setActivePinia(createPinia())
    const game = useGame()
    game.buildings.set(1, building)
    game.vehicles.set(7, { id: 7, buildingId: 1 } as never)
    game.vehicles.set(8, { id: 8, buildingId: 2 } as never)
    game.removeBuilding(1)
    expect(game.buildings.size).toBe(0)
    expect([...game.vehicles.keys()]).toEqual([8])
  })
})
