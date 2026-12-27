import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { parseEntry } from '@/admin/content'
import { useGame } from '@/game'
import { isRinging } from '@/lib/call'
import { bandLabels, bandOf, cornerOf, COVERAGE_COLORS, TILE, tilesOf } from '@/lib/coverage'
import { progressOf, waitsForTransport } from '@/lib/mission'
import { change, dayName, inTimeShare, shortDay } from '@/lib/statistics'
import type { Mission } from '@/lib/types'
import { useMissionList } from '@/missionList'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))

beforeEach(() => {
  setActivePinia(createPinia())
  vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
  vi.stubGlobal('document', { addEventListener: () => {}, cookie: 'XSRF-TOKEN=x' })
})

const mission = (changes: Partial<Mission>): Mission => ({
  id: 1, version: 1, org: 'call', keyword: 'Notruf', description: 'Hilfe!', address: '', lat: 50, lon: 11, credits: 0,
  durationSeconds: 60, workRemainingMs: 60_000, workSpeed: 1, createdAt: '2026-12-24T12:00:00Z', vehiclesEnroute: 0,
  containers: [], phases: [], guard: false, extras: [], vehiclesOnSite: 0, personnelOnSite: {}, requirements: [], withEnroute: [], helpfulTypes: [], helpfulEquipment: [], persons: [],
  reports: [], ownerId: 7, ownerName: 'Clara', major: false, global: false, helpers: {}, protocol: {}, vehicleIds: [], queued: [],
  call: { state: 'RINGING', answered: false, opening: 'Hilfe!', answers: [], options: [] }, ...changes,
})

describe('emergency calls', () => {
  const update = (data: Mission) => useGame().apply({ type: 'mission.updated', at: '', data })
  const classified = { state: 'CLASSIFIED', answered: true, opening: 'Hilfe!', answers: [], options: [] } as const

  it('announces only what differs on scene, not the own classification', () => {
    const game = useGame()
    game.me = { id: 7 } as never
    game.apply({ type: 'mission.created', at: '', data: mission({}) })
    expect(isRinging(game.missions.get(1))).toBe(true)
    update(mission({ version: 2, keyword: 'Pkw-Brand', org: 'fire', address: 'Weg 1', call: { ...classified, answers: [], options: [] } }))
    expect(isRinging(game.missions.get(1))).toBe(false)
    expect(game.toasts).toHaveLength(0)
    update(mission({ version: 3, keyword: 'Müll', org: 'fire', address: 'Weg 1', call: undefined }))
    expect(game.toasts.map((t) => t.text)).toEqual(['Lage anders als gemeldet: Müll, Weg 1'])
    update(mission({ version: 4, keyword: 'Schuppen', org: 'fire', address: 'Weg 1', call: undefined }))
    expect(game.toasts.at(-1)!.text).toBe('Lage verschärft: Schuppen, Weg 1')
  })

  it('has no progress while ringing', () => {
    const ringing = mission({ durationSeconds: 0, workRemainingMs: 0, workSpeed: 1 })
    expect(progressOf(ringing, 0)).toBe(0)
    expect(waitsForTransport(ringing)).toBe(false)
  })

  it('offers waiting calls as next open mission', () => {
    const game = useGame()
    game.missions = new Map([[1, mission({ id: 1, call: undefined })], [2, mission({ id: 2, call: undefined })], [3, mission({ id: 3 })]])
    expect(useMissionList().nextOpen(1)).toBe(3)
  })
})

describe('coverage', () => {
  it('splits the time limit into equal bands', () => {
    expect([0, 179, 180, 719, 720].map((s) => bandOf(s, 12))).toEqual([0, 0, 1, 3, 3])
    expect(bandLabels(10).map((b) => b.label)).toEqual(['bis 2:30 min', 'bis 5:00 min', 'bis 7:30 min', 'bis 10:00 min'])
    expect(bandLabels(10)).toHaveLength(COVERAGE_COLORS.length)
  })

  it('groups cells into tiles', () => {
    const tiles = tilesOf({ zoom: 17, cells: [TILE, 0, 10, TILE + 5, 7, 20, 3 * TILE, TILE - 1, 30] })
    expect(tiles).toEqual([
      { x: TILE, y: 0, cells: [[0, 0, 10], [5, 7, 20]] },
      { x: 3 * TILE, y: 0, cells: [[0, TILE - 1, 30]] },
    ])
  })

  it('knows where a cell lies', () => {
    expect(cornerOf(1, 1, 1)).toEqual([0, 0])
    const [lat, lon] = cornerOf(0, 0, 3)
    expect(lat).toBeCloseTo(85.0511, 3)
    expect(lon).toBe(-180)
  })
})

describe('statistics', () => {
  it('compares with the period before', () => {
    expect(change(112, 100)).toBe('12 % mehr')
    expect(change(50, 100)).toBe('50 % weniger')
    expect(change(0, 3)).toBe('100 % weniger')
    expect(change(4, 0)).toBe('davor keine')
    expect(change(0, 0)).toBe('unverändert')
    expect(change(1001, 1000)).toBe('fast unverändert')
  })
  it('names days in German', () => {
    expect(shortDay('2026-01-05')).toMatch(/^05\.01\.?$/)
    expect(dayName('2026-01-05')).toBe('05.01.2026')
  })

  it('counts missed missions as too late', () => {
    expect(inTimeShare({ limitMinutes: 12, inTime: 3, late: 1, missed: 2 })).toBe(0.5)
    expect(inTimeShare({ limitMinutes: 12, inTime: 0, late: 0, missed: 0 })).toBeUndefined()
  })
})

describe('call script', () => {
  it('has to be an object', () => {
    expect(parseEntry('mission-templates', '{"key":"a","call":[]}')).toHaveProperty('error')
    expect(parseEntry('mission-templates', '{"key":"a","call":{"opening":"x"}}')).toHaveProperty('data')
  })
})
