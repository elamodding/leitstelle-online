import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { parsePath } from '@/admin/store'
import { useGame } from '@/game'
import { canClaim, eventEffects } from '@/lib/events'
import { buildingIcon, uploadedIcon, vehicleIcon } from '@/lib/icons'
import type { Building, BuildingType, GameEvent, Profile, VehicleType, World } from '@/lib/types'

const at = '2026-12-24T12:00:00Z'
const event: GameEvent = {
  id: 1, name: 'Winter', description: '', theme: 'WINTER', startAt: at, endAt: at, announced: false, creditsPercent: 25,
  discountPercent: 0, ratePercent: 50, templates: [], templateFactor: 1, goal: 10, rewardCredits: 5000,
}

beforeEach(() => {
  setActivePinia(createPinia())
  const store = new Map<string, string>()
  vi.stubGlobal('localStorage', { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v) })
  vi.stubGlobal('document', { addEventListener: () => {}, cookie: 'XSRF-TOKEN=x' })
})

const world = (changes: Partial<World> = {}, limits: Partial<World['limits']> = {}): World => {
  const base = useGame().world
  return { ...base, ...changes, limits: { ...base.limits, ...limits } }
}

describe('events', () => {
  it('describes only what the event changes', () => {
    expect(eventEffects(event)).toEqual([
      '+25 % Credits für Einsätze', '50 % mehr Einsätze', '5.000 Credits Belohnung für 10 abgeschlossene Einsätze',
    ])
    expect(eventEffects({ ...event, area: [], templates: ['a'] })[2]).toBe('Besondere Einsätze im betroffenen Gebiet')
  })
  it('offers the reward once the goal is reached, and only once', () => {
    expect(canClaim({ event, running: true, missions: 9, claimed: false })).toBe(false)
    expect(canClaim({ event, running: false, missions: 10, claimed: false })).toBe(true)
    expect(canClaim({ event, running: true, missions: 12, claimed: true })).toBe(false)
    expect(canClaim({ event: { ...event, goal: 0 }, running: true, missions: 5, claimed: false })).toBe(false)
  })
})

describe('uploaded icons', () => {
  it('accepts only references made by the server', () => {
    expect(uploadedIcon('img:12')).toBe('/api/v1/icons/12.png')
    for (const bad of [undefined, '', 'truck', 'img:', 'img:1"onerror=', 'img:1/../2']) expect(uploadedIcon(bad)).toBeUndefined()
  })
  it('keeps uploaded vehicle pictures upright', () => {
    expect(vehicleIcon('img:3', 'fire')).toContain('upright')
    expect(vehicleIcon('truck', 'fire')).not.toContain('upright')
    expect(buildingIcon('img:3', 'fire')).toContain('/api/v1/icons/3.png')
    expect(buildingIcon('hospital', 'ems')).toContain('<svg')
  })
})

describe('world settings', () => {
  const type = { id: 1, cost: 1001, baseSlots: 1, capacity: {} } as BuildingType

  it('rounds prices like the server and gives away the first stations', () => {
    const game = useGame()
    game.world = world({}, { buildingFactor: 0.5, vehicleFactor: 0.8, freeStations: 1 })
    game.buildingTypes = [type]
    expect(game.buildingPrice(type, false)).toBe(0)
    expect(game.buildingPrice(type, true)).toBe(501)
    expect(game.buildingPrice({ ...type, baseSlots: 0 }, false)).toBe(501)
    expect(game.vehiclePrice({ cost: 1001 } as VehicleType)).toBe(801)
    game.apply({ type: 'building.updated', at, data: { id: 5, typeId: 1, slots: 1 } as Building })
    expect(game.buildingPrice(type, false)).toBe(501)
  })
  it('makes a dear station cheaper only as the very first building', () => {
    const game = useGame()
    game.world = world({}, { buildingFactor: 0.5, freeStations: 0 })
    game.buildingTypes = [type]
    const barracks = { ...type, id: 2, capacity: { firstCost: 601 } } as BuildingType
    expect(game.buildingPrice(barracks, false)).toBe(301)
    expect(game.buildingPrice(barracks, true)).toBe(501)
    game.apply({ type: 'building.updated', at, data: { id: 5, typeId: 1, slots: 1 } as Building })
    expect(game.buildingPrice(barracks, false)).toBe(501)
  })
  it('updates events and tickets live', () => {
    const game = useGame()
    game.apply({ type: 'events.updated', at, data: [{ event, running: true, missions: 3, claimed: false }] })
    expect(game.runningEvents).toHaveLength(1)
    game.apply({ type: 'ticket.updated', at, data: { id: 7, unread: 1 } })
    expect(game.world.unreadTickets).toBe(1)
    expect(game.toasts.at(-1)?.text).toContain('Ticket')
    expect(game.ticketChange?.id).toBe(7)
  })
  it('hides a closed announcement and remembers read news', () => {
    const game = useGame()
    game.world = world({ banners: [{ id: 1, text: 'a', level: 'INFO' }, { id: 2, text: 'b', level: 'WARNING' }], newsAt: at })
    game.hideBanner(1)
    expect(game.banners.map((b) => b.id)).toEqual([2])
    expect(game.newsUnread).toBe(true)
    game.markNewsRead()
    expect(game.newsUnread).toBe(false)
    expect(localStorage.getItem('newsSeen')).toBe(at)
  })
  it('loads the world again after a change', async () => {
    const game = useGame()
    vi.spyOn(Math, 'random').mockReturnValue(0)
    const next = world({ snippets: ['Neu'] })
    vi.stubGlobal('fetch', vi.fn(() => Promise.resolve({ ok: true, status: 200, text: () => Promise.resolve(JSON.stringify(next)) })))
    game.apply({ type: 'world.changed', at, data: {} })
    await vi.waitFor(() => expect(game.world.snippets).toEqual(['Neu']))
  })
  it('resumes at the speed from before the pause if the team still allows it', async () => {
    const game = useGame()
    const sent: unknown[] = []
    vi.stubGlobal('fetch', vi.fn((_: string, init: { body: string }) => {
      const { speed } = JSON.parse(init.body) as { speed: number }
      sent.push(speed)
      return Promise.resolve({ ok: true, status: 200, text: () => Promise.resolve(JSON.stringify({ gameSpeed: speed })) })
    }))
    game.me = { gameSpeed: 3 } as Profile
    await game.togglePause()
    await game.togglePause()
    await game.togglePause()
    game.world = world({}, { maxSpeed: 2 })
    await game.togglePause()
    expect(sent).toEqual([0, 3, 0, 1])
  })
})

describe('admin pages', () => {
  it('finds the new pages by their address', () => {
    expect(parsePath('/admin/tickets/12')).toEqual({ page: 'tickets', id: '12' })
    expect(parsePath('/admin/events/neu')).toEqual({ page: 'events', id: 'neu' })
    expect(parsePath('/admin/system')).toEqual({ page: 'system', id: undefined })
  })
})
