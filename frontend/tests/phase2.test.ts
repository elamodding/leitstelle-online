import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ref, shallowReactive } from 'vue'
import { formatMoment } from '@/lib/format'
import { arrangeMissions, isInReach, sharedReach, type MissionPhase, type MissionSort } from '@/lib/mission'
import { useSorting } from '@/lib/sorting'
import type { Building, Mission, RequirementStatus, Vehicle, VehicleType } from '@/lib/types'
import {
  availability,
  DISTANCES,
  inRange,
  inReach,
  isAirborne,
  neededTypes,
  VEHICLE_TABS,
  withinDistance,
} from '@/lib/vehicles'
import { useMissionList } from '@/missionList'

// Der Store braucht vom Spielzustand nur Einsätze und Gebäude. Der echte verlangt ein DOM.
const game = shallowReactive({ missions: new Map<number, Mission>(), get shownMissions() { return this.missions }, buildings: new Map<number, Building>() })
vi.mock('@/game', () => ({ useGame: () => game }))

const open: RequirementStatus = { type: 'vehicle', key: 'LF', category: 'Fahrzeuge', label: 'Löschfahrzeug', required: 1, present: 0 }
const done: RequirementStatus = { ...open, present: 1 }

function mission(id: number, extra: Partial<Mission> = {}): Mission {
  return {
    id,
    keyword: `Einsatz ${id}`,
    address: 'Teststraße 1',
    lat: 52,
    lon: 13,
    credits: 100,
    vehiclesEnroute: 0,
    vehiclesOnSite: 0,
    durationSeconds: 100,
    phases: [], workRemainingMs: 100_000,
    queued: [],
    persons: [],
    requirements: [open],
    withEnroute: [open],
    helpfulTypes: [[1]],
    ...extra,
  } as Mission
}

describe('formatMoment', () => {
  // 22.12.2026, 15:00 Uhr in Berlin (Winterzeit, UTC+1).
  const now = Date.parse('2026-12-22T14:00:00Z')

  it('names today, yesterday and older days with German clock time', () => {
    expect(formatMoment('2026-12-22T10:27:00Z', now)).toBe('vor 4 Stunden (heute um 11:27 Uhr)')
    expect(formatMoment('2026-12-21T10:27:00Z', now)).toBe('vor einem Tag (gestern um 11:27 Uhr)')
    expect(formatMoment('2026-12-18T10:27:00Z', now)).toBe('vor 4 Tagen (am 18.12. um 11:27 Uhr)')
  })

  it('switches the day at midnight in Berlin, not in UTC', () => {
    // 23:30 UTC ist in Berlin schon der 22.12.
    expect(formatMoment('2026-12-21T23:30:00Z', now)).toContain('(heute um 00:30 Uhr)')
    expect(formatMoment('2026-12-21T22:30:00Z', now)).toContain('(gestern um 23:30 Uhr)')
  })

  it('uses summer time and counts calendar days across the clock change', () => {
    expect(formatMoment('2026-07-01T10:00:00Z', Date.parse('2026-07-01T12:00:00Z'))).toContain('(heute um 12:00 Uhr)')
    // Umstellung am 29.03.2026: Der Tag hat nur 23 Stunden.
    expect(formatMoment('2026-03-28T11:00:00Z', Date.parse('2026-03-29T10:00:00Z'))).toContain('(gestern um 12:00 Uhr)')
  })

  it('does not call a moment two calendar days ago "gestern"', () => {
    // 22.12. 01:00 Uhr, Zeitpunkt 20.12. 19:00 Uhr (30 Stunden zuvor).
    expect(formatMoment('2026-12-20T18:00:00Z', Date.parse('2026-12-22T00:00:00Z'))).toBe(
      'vor einem Tag (am 20.12. um 19:00 Uhr)',
    )
  })
})

describe('arrangeMissions', () => {
  const list = [
    mission(2, { keyword: 'Zimmerbrand', credits: 900, lat: 52.1 }),
    mission(1, { keyword: 'Ölspur', credits: 500, lat: 52.3, vehiclesEnroute: 1, withEnroute: [done], address: 'Ahornweg 3' }),
    mission(3, { keyword: 'Wohnhausbrand', previousKeyword: 'Kellerbrand', credits: 900, lat: 52.2, vehiclesOnSite: 1, requirements: [done], withEnroute: [done] }),
  ]
  const ids = (sort: MissionSort, search = '', phases: MissionPhase[] = [], stations = [{ lat: 52, lon: 13 }]) =>
    arrangeMissions(list, { sort, search, phases: new Set(phases), stations }).map((m) => m.id)

  it('sorts in every way with the id as tie breaker', () => {
    expect(ids('oldest')).toEqual([1, 2, 3])
    expect(ids('newest')).toEqual([3, 2, 1])
    expect(ids('credits')).toEqual([2, 3, 1])
    expect(ids('distance')).toEqual([2, 3, 1])
    // Zuerst, wo noch niemand ist, zuletzt, was von allein läuft.
    expect(ids('urgent')).toEqual([2, 1, 3])
  })

  it('measures the distance to the nearest station and tolerates none', () => {
    expect(ids('distance', '', [], [{ lat: 52, lon: 13 }, { lat: 52.31, lon: 13 }])).toEqual([1, 2, 3])
    expect(ids('distance', '', [], [])).toEqual([1, 2, 3])
  })

  it('filters by phase', () => {
    expect(ids('oldest', '', ['open'])).toEqual([2])
    expect(ids('oldest', '', ['enroute', 'working'])).toEqual([1, 3])
  })

  it('searches keyword, previous keyword and address without case', () => {
    expect(ids('oldest', '  zimmer ')).toEqual([2])
    expect(ids('oldest', 'KELLER')).toEqual([3])
    expect(ids('oldest', 'ahorn')).toEqual([1])
    expect(ids('oldest', 'brand', ['working'])).toEqual([3])
    expect(ids('oldest', 'gibt es nicht')).toEqual([])
  })

  it('leaves the input untouched', () => {
    ids('newest')
    expect(list.map((m) => m.id)).toEqual([2, 1, 3])
  })
})

describe('vehicles', () => {
  const vehicle = (status: number, missionId?: number) => ({ status, missionId, nextMissionIds: [] as number[] }) as unknown as Vehicle
  const type = (org: string, roles: string[] = [], extra: Record<string, unknown> = {}) =>
    ({ org, capabilities: { roles, ...extra } }) as unknown as VehicleType

  it('knows which vehicles can be alarmed', () => {
    expect(availability(vehicle(2), 5)).toBe('free')
    expect(availability(vehicle(1), 5)).toBe('free')
    expect(availability(vehicle(6), 5)).toBeUndefined()
    expect(availability(vehicle(3, 7), 5)).toBe('busy')
    expect(availability(vehicle(4, 7), 5)).toBe('busy')
    expect(availability(vehicle(3, 5), 5)).toBeUndefined()
    expect(availability(vehicle(4, 5), 5)).toBeUndefined()
    expect(availability({ ...vehicle(4, 7), nextMissionIds: [8, 5] }, 5)).toBeUndefined()
    expect(availability({ ...vehicle(4, 7), nextMissionIds: [8] }, 5)).toBe('busy')
  })

  it('limits by driving distance, the last step showing all', () => {
    const time = { vehicleId: 1, seconds: 1, meters: 10_000 }
    expect(withinDistance(time, 10)).toBe(true)
    expect(withinDistance(time, 5)).toBe(false)
    expect(withinDistance({ ...time, meters: 320_000 }, 250)).toBe(true)
    expect(withinDistance(undefined, 1)).toBe(true)
  })

  it('limits ground vehicles only', () => {
    const settings = { maxDistanceKm: 5, allianceRadio: false, callsignScheme: '', calls: 'SOME', situationReports: false, autoTransport: false, fireWatch: false, showOnline: true, simple: false, setup: false, tutorial: false, foreignDesigns: true, learning: false, lessons: [] as string[] } as const
    const time = { vehicleId: 1, seconds: 1, meters: 10_000 }
    expect(inRange(type('fire'), time, settings)).toBe(false)
    expect(inRange(undefined, time, settings)).toBe(false)
    expect(inRange(type('ems', [], { air: true }), time, settings)).toBe(true)
  })

  it('lets only helicopters cross the whole map', () => {
    const berlin = { lat: 52.52, lon: 13.4 }
    const munich = { lat: 48.14, lon: 11.58 }
    const leipzig = { lat: 51.34, lon: 12.37 }
    expect(inReach(type('fire'), berlin, munich, 250)).toBe(false)
    expect(inReach(type('fire'), berlin, leipzig, 250)).toBe(true)
    expect(inReach(type('ems', [], { air: true }), berlin, munich, 250)).toBe(true)
  })

  it('offers exactly the distances the server accepts', () => {
    expect(DISTANCES).toEqual([1, 5, 10, 20, 40, 50, 100, 200, 250])
  })

  it('assigns vehicle types to tabs', () => {
    const tabs = (t: VehicleType) => VEHICLE_TABS.filter((tab) => tab.matches(t)).map((tab) => tab.key)
    expect(tabs(type('fire', ['LF', 'RW']))).toEqual(['all', 'lf'])
    expect(tabs(type('fire', ['DLK']))).toEqual(['all', 'fire'])
    expect(tabs(type('ems'))).toEqual(['all', 'ems'])
    expect(tabs(type('police'))).toEqual(['all', 'police'])
    expect(tabs(type('police', ['RIOT']))).toEqual(['all', 'riot'])
    expect(tabs(type('thw'))).toEqual(['all', 'thw'])
    expect(isAirborne(type('ems', [], { air: true }))).toBe(true)
    expect(isAirborne(type('ems'))).toBe(false)
    expect(isAirborne(undefined)).toBe(false)
  })

  it('collects the types that help with requirements still open', () => {
    const m = mission(1, { withEnroute: [open, done, open], helpfulTypes: [[1, 2], [3], [2, 4]] })
    expect([...neededTypes(m)].sort()).toEqual([1, 2, 4])
    expect(neededTypes(mission(1, { withEnroute: [done] })).size).toBe(0)
  })
})

describe('useSorting', () => {
  const rows = ref([
    { id: 3, name: 'LF 10', km: 2 },
    { id: 1, name: 'LF 2', km: 10 },
    { id: 2, name: 'Ölwehr', km: 2 },
  ])
  const sorting = () => useSorting(rows, { name: (r) => r.name, km: (r) => r.km }, 'km')

  it('sorts numbers numerically and uses the id for ties', () => {
    const { sorted, sortBy, ariaSort } = sorting()
    expect(sorted.value.map((r) => r.id)).toEqual([2, 3, 1])
    expect(ariaSort('km')).toBe('ascending')
    expect(ariaSort('name')).toBe('none')
    sortBy('km')
    expect(sorted.value.map((r) => r.id)).toEqual([1, 2, 3])
    expect(ariaSort('km')).toBe('descending')
  })

  it('sorts texts the German way and starts ascending on a new column', () => {
    const { sorted, sortBy, ariaSort } = sorting()
    sortBy('km')
    sortBy('name')
    expect(ariaSort('name')).toBe('ascending')
    expect(sorted.value.map((r) => r.name)).toEqual(['LF 2', 'LF 10', 'Ölwehr'])
    expect(rows.value[0].id).toBe(3)
  })
})

describe('missionList store', () => {
  const stored = new Map<string, string>()

  beforeEach(() => {
    stored.clear()
    vi.stubGlobal('localStorage', {
      getItem: (key: string) => stored.get(key) ?? null,
      setItem: (key: string, value: string) => stored.set(key, value),
    })
    game.missions = new Map([1, 2, 3].map((id) => [id, mission(id)]))
    game.buildings = new Map()
    setActivePinia(createPinia())
  })
  afterEach(() => vi.unstubAllGlobals())

  it('pages through the visible order and wraps around', () => {
    const list = useMissionList()
    expect(list.neighbour(1, 1)).toBe(2)
    expect(list.neighbour(3, 1)).toBe(1)
    expect(list.neighbour(1, -1)).toBe(3)
    list.sort = 'newest'
    expect(list.neighbour(3, 1)).toBe(2)
  })

  it('handles a hidden current mission, a single one and an empty list', () => {
    const list = useMissionList()
    expect(list.neighbour(99, 1)).toBe(1)
    expect(list.neighbour(99, -1)).toBe(3)
    list.search = 'Einsatz 2'
    expect(list.neighbour(2, 1)).toBeUndefined()
    expect(list.neighbour(1, 1)).toBe(2)
    list.search = 'nichts'
    expect(list.neighbour(1, 1)).toBeUndefined()
    expect(list.nextOpen(1)).toBeUndefined()
  })

  it('hides missions on demand, remembers them and shows them again', () => {
    const list = useMissionList()
    list.toggleHidden(2)
    expect(list.visible.map((m) => m.id)).toEqual([1, 3])
    expect(list.neighbour(1, 1)).toBe(3)
    expect(list.hiddenMissions.map((m) => m.id)).toEqual([2])
    setActivePinia(createPinia())
    const again = useMissionList()
    again.showsHidden = true
    expect(again.visible.map((m) => m.id)).toEqual([2])
    again.toggleHidden(2)
    expect(again.hiddenMissions).toEqual([])
    expect(JSON.parse(stored.get('hiddenMissions.undefined')!)).toEqual([])
  })

  it('jumps to the next mission that still lacks something', () => {
    game.missions = new Map([
      [1, mission(1)],
      [2, mission(2, { withEnroute: [done] })],
      [3, mission(3)],
    ])
    const list = useMissionList()
    expect(list.nextOpen(1)).toBe(3)
    expect(list.nextOpen(3)).toBe(1)
    expect(list.nextOpen(2)).toBe(3)
    expect(list.nextOpen(99)).toBe(1)
    game.missions = new Map([[1, mission(1)]])
    expect(list.nextOpen(1)).toBeUndefined()
  })

  it('counts, toggles filters and remembers the sort order', async () => {
    game.missions = new Map([
      [1, mission(1)],
      [2, mission(2, { vehiclesEnroute: 1, withEnroute: [done] })],
      [3, mission(3, { vehiclesEnroute: 1 })],
    ])
    stored.set('missionSort', 'credits')
    const list = useMissionList()
    expect(list.sort).toBe('credits')
    expect(list.counts).toEqual({ open: 1, short: 1, enroute: 1, working: 0 })
    list.togglePhase('enroute')
    expect(list.visible.map((m) => m.id)).toEqual([2])
    list.togglePhase('enroute')
    expect(list.visible).toHaveLength(3)
    list.sort = 'newest'
    await Promise.resolve()
    expect(stored.get('missionSort')).toBe('newest')
  })
})

describe('isInReach', () => {
  const near = { lat: 52, lon: 13 }
  const shared = (extra: Partial<Mission> = {}) => mission(9, { lat: 48, lon: 11, allianceId: 4, ownerId: 7, queued: [], ...extra })
  const shown = (m: Mission, km = 250, stations = [near], involved = false) => isInReach(m, 1, km, stations, () => involved)

  it('hides only distant missions shared by others', () => {
    expect(shown(shared())).toBe(false)
    expect(shown(shared({ lat: 53.9, lon: 13 }))).toBe(true)
    expect(shown(shared(), 250, [near, { lat: 48.1, lon: 11 }])).toBe(true)
    expect(shown(shared({ ownerId: 1 }))).toBe(true)
    expect(shown(shared({ major: true }))).toBe(true)
  })

  it('keeps missions with own vehicles and shows everything without a limit or station', () => {
    expect(shown(shared(), 250, [near], true)).toBe(true)
    expect(shown(shared({ queued: [{ id: 3, userId: 1, typeId: 1, callsign: 'x' }] }))).toBe(true)
    expect(shown(shared(), 0)).toBe(true)
    expect(shown(shared(), 250, [])).toBe(true)
  })

  it('has its own limit for THW missions if the player owns a THW station', () => {
    const limits = { allianceMissionKm: 250, thwMissionKm: 0 }
    expect(sharedReach({ org: 'thw' }, limits, true)).toBe(0)
    expect(sharedReach({ org: 'thw' }, limits, false)).toBe(250)
    expect(sharedReach({ org: 'fire' }, limits, true)).toBe(250)
    expect(sharedReach({ org: 'thw' }, { ...limits, thwMissionKm: 600 }, true)).toBe(600)
    expect(sharedReach({ org: 'thw' }, { allianceMissionKm: 0, thwMissionKm: 600 }, true)).toBe(0)
  })
})
