import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isAbove, mergeEntries, moveRank, refreshEntries } from '@/lib/alliance'
import { mentions, splitMentions } from '@/lib/chat'
import { arrangeMissions, scopesOf, type MissionScope } from '@/lib/mission'
import { playChat } from '@/lib/sound'
import type { Alliance, ChatMessage, Mission, RadioMessage, Rank, RankDraft, TreasuryEntry, Vehicle } from '@/lib/types'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.mock('@/speech', () => ({ playCall: vi.fn(), speak: vi.fn(), silence: vi.fn(), canSpeak: () => true }))

const mission = (id: number, extra: Partial<Mission> = {}) =>
  ({ id, version: 1, keyword: `Einsatz ${id}`, address: 'Teststraße 1', ownerId: 1, ownerName: 'Ich', major: false, persons: [], vehicleIds: [], vehiclesEnroute: 0, vehiclesOnSite: 0, ...extra }) as Mission

describe('ranks', () => {
  it('puts only higher ranks above others', () => {
    const at = (position: number) => ({ position }) as Rank
    expect(isAbove(at(0), at(1))).toBe(true)
    expect(isAbove(at(1), at(1))).toBe(false)
    expect(isAbove(at(3), at(2))).toBe(false)
  })
  it('moves ranks but never the leader or the lowest one', () => {
    const ranks = ['Leitung', 'A', 'B', 'Mitglied'].map((name) => ({ name }) as RankDraft)
    const names = (index: number, by: -1 | 1) => moveRank(ranks, index, by).map((r) => r.name).join()
    expect(names(1, 1)).toBe('Leitung,B,A,Mitglied')
    expect(names(2, -1)).toBe('Leitung,B,A,Mitglied')
    for (const [index, by] of [[0, 1], [1, -1], [2, 1], [3, -1]] as const) expect(moveRank(ranks, index, by)).toBe(ranks)
  })
})

describe('treasury statement', () => {
  const entry = (id: number, amount = 1) => ({ id, amount }) as TreasuryEntry
  const page = (from: number) => Array.from({ length: 50 }, (_, i) => entry(from - i))

  it('merges by id, newest first, and takes the newer row', () => {
    const merged = mergeEntries([entry(2), entry(1)], [entry(3), entry(2, 9)])
    expect(merged.map((e) => [e.id, e.amount])).toEqual([[3, 1], [2, 9], [1, 1]])
  })
  it('drops the old line once the tax of a day moved up', () => {
    const tax = (id: number, amount: number) => ({ ...entry(id, amount), member: 'Max', taxDay: '2026-12-27' })
    const merged = mergeEntries([entry(3), tax(2, 100)], [tax(4, 200), entry(3)])
    expect(merged.map((e) => [e.id, e.amount])).toEqual([[4, 200], [3, 1]])
  })
  it('keeps older pages unless there would be a gap', () => {
    const kept = refreshEntries(page(100), page(110))
    expect(kept.restarted).toBe(false)
    expect(kept.entries).toHaveLength(60)
    const restarted = refreshEntries(page(100), page(200))
    expect(restarted.restarted).toBe(true)
    expect(restarted.entries[0]!.id).toBe(200)
    expect(restarted.entries).toHaveLength(50)
    expect(refreshEntries([], [entry(1)]).restarted).toBe(true)
  })
})

describe('mentions', () => {
  const names = ['Max', 'Max Muster', 'Jörg (THW)', 'a.b']
  const found = (text: string) => splitMentions(text, names).flatMap((p) => p.mention ?? [])

  it('prefers the longest name and ignores case', () => {
    expect(found('Hallo @max muster und @MAX!')).toEqual(['Max Muster', 'Max'])
  })
  it('handles spaces and special characters', () => {
    expect(found('@Jörg (THW): kommst du? @a.b')).toEqual(['Jörg (THW)', 'a.b'])
    expect(found('@axb')).toEqual([])
  })
  it('does not match inside longer words or mail addresses', () => {
    expect(found('@Maximilian post@max @')).toEqual([])
  })
  it('keeps the whole text', () => {
    const text = '@Max, @@Max Muster und @niemand <b>'
    expect(splitMentions(text, names).map((p) => p.text).join('')).toBe(text)
    expect(splitMentions('', names)).toEqual([])
  })
  it('knows whether I am meant', () => {
    const parts = splitMentions('@Max Muster bitte', names)
    expect(mentions(parts, 'Max Muster')).toBe(true)
    expect(mentions(parts, 'Max')).toBe(false)
    expect(mentions(parts, undefined)).toBe(false)
  })
})

describe('mission scopes', () => {
  const list = [
    mission(1),
    mission(2, { allianceId: 7 }),
    mission(3, { ownerId: 2, allianceId: 7 }),
    mission(4, { ownerId: 2, allianceId: 7, major: true }),
  ]
  const shown = (scopes: MissionScope[], sort: 'oldest' | 'shared' = 'oldest') =>
    arrangeMissions([...list], { phases: new Set(), search: '', sort, stations: [], scopes: new Set(scopes), me: 1 }).map((m) => m.id)

  it('assigns own, alliance and major', () => {
    expect(list.map((m) => scopesOf(m, 1))).toEqual([['own'], ['own', 'alliance'], ['alliance'], ['major']])
  })
  it('filters by any of the chosen scopes', () => {
    expect(shown([])).toEqual([1, 2, 3, 4])
    expect(shown(['own'])).toEqual([1, 2])
    expect(shown(['alliance'])).toEqual([2, 3])
    expect(shown(['own', 'major'])).toEqual([1, 2, 4])
  })
  it('sorts shared missions first', () => {
    expect(shown([], 'shared')).toEqual([2, 3, 4, 1])
  })
})

describe('live events of the alliance', () => {
  beforeEach(() => {
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => undefined })
    vi.stubGlobal('document', { addEventListener: () => undefined, hidden: false })
    vi.useFakeTimers()
    vi.mocked(playChat).mockClear()
    setActivePinia(createPinia())
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  const at = ''
  const alliance = (version: number, extra: Partial<Alliance> = {}) =>
    ({ id: 7, version, treasury: 100, rights: ['MAJOR'], members: [{ id: 2, name: 'Kim' }], requests: [], ...extra }) as unknown as Alliance
  const signedIn = () => {
    const game = useGame()
    game.me = { id: 1, name: 'Ich', credits: 0 } as NonNullable<typeof game.me>
    return game
  }

  it('takes only newer alliance data', () => {
    const game = signedIn()
    game.apply({ type: 'alliance.updated', at, data: alliance(3) })
    game.apply({ type: 'alliance.updated', at, data: alliance(2, { treasury: 5 }) })
    expect(game.alliance?.treasury).toBe(100)
    game.apply({ type: 'alliance.treasury', at, data: { version: 4, treasury: 250 } })
    game.apply({ type: 'alliance.treasury', at, data: { version: 3, treasury: 1 } })
    expect(game.alliance).toMatchObject({ treasury: 250, rights: ['MAJOR'] })
    expect(game.can('MAJOR')).toBe(true)
    expect(game.can('MEMBERS')).toBe(false)
    expect(game.memberName(2)).toBe('Kim')
    expect(game.memberName(9)).toBe('Unbekannt')
  })

  it('announces new invitations once', () => {
    const game = signedIn()
    const invitation = { allianceId: 7, name: 'Nord', tag: 'N', kind: 'INVITATION' as const, createdAt: at }
    game.apply({ type: 'alliance.requests', at, data: [invitation] })
    game.apply({ type: 'alliance.requests', at, data: [invitation] })
    expect(game.allianceRequests).toHaveLength(1)
    expect(game.toasts.map((t) => t.text)).toEqual(['Einladung in den Verbund Nord'])
  })

  it('orders, replaces and deletes chat messages', () => {
    const game = signedIn()
    const chat = (id: number, extra: Partial<ChatMessage> = {}) =>
      game.apply({ type: 'chat.message', at, data: { id, userId: 2, text: `t${id}`, deleted: false, ...extra } as ChatMessage })
    chat(2)
    chat(1)
    chat(2, { text: 'neu' })
    expect(game.chat.map((m) => m.text)).toEqual(['t1', 'neu'])
    chat(1, { deleted: true })
    expect(game.chat.map((m) => m.id)).toEqual([2])
    expect(playChat).not.toHaveBeenCalled()
    game.toggleChatSound()
    expect(playChat).toHaveBeenCalledOnce()
    vi.mocked(playChat).mockClear()
    chat(3, { userId: 1 })
    expect(playChat).not.toHaveBeenCalled()
    chat(4)
    expect(playChat).toHaveBeenCalledTimes(1)
  })

  it('mixes radio messages of others into the own ones', () => {
    const game = signedIn()
    const radio = (id: number, userId: number, handled = false) => ({ id, userId, status: 5, handled }) as RadioMessage
    game.apply({ type: 'radio.message', at, data: radio(1, 1) })
    game.apply({ type: 'alliance.radio', at, data: radio(2, 2) })
    expect(game.radio.map((r) => r.id)).toEqual([2, 1])
    game.apply({ type: 'alliance.radio', at, data: radio(2, 2, true) })
    expect(game.radio.map((r) => r.id)).toEqual([1])
  })

  it('shows shared missions and removes withdrawn ones, but never the own ones', () => {
    const game = signedIn()
    game.apply({ type: 'mission.shared', at, data: mission(1, { allianceId: 7 }) })
    game.apply({ type: 'mission.shared', at, data: mission(2, { ownerId: 2, ownerName: 'Kim', allianceId: 7, keyword: 'Brand' }) })
    expect(game.toasts.map((t) => t.text)).toEqual(['Kim gibt einen Einsatz frei: Brand, Teststraße 1'])
    game.dialog = { kind: 'mission', id: 2 }
    game.apply({ type: 'mission.withdrawn', at, data: { id: 1 } })
    game.apply({ type: 'mission.withdrawn', at, data: { id: 2 } })
    expect([...game.missions.keys()]).toEqual([1])
    expect(game.dialog).toBeNull()
  })

  it('shows vehicles of others on the map and lists them at their mission', () => {
    const game = signedIn()
    game.apply({ type: 'alliance.vehicle', at, data: { id: 5, version: 2, userId: 2 } as Vehicle })
    expect(game.findVehicle(5)?.userId).toBe(2)
    expect(game.comradeVehicles.size).toBe(0)
    game.apply({ type: 'mission.shared', at, data: mission(1, { ownerId: 2, allianceId: 7, vehicleIds: [5] }) })
    game.apply({ type: 'alliance.vehicle', at, data: { id: 5, version: 1, userId: 3 } as Vehicle })
    expect(game.findVehicle(5)?.userId).toBe(2)
    expect(game.comradeVehicles.size).toBe(1)
  })

  it('keeps the buildings of members up to date', async () => {
    const game = signedIn()
    const map = vi.spyOn(api, 'allianceMap').mockResolvedValue({ buildings: [], vehicles: [] })
    const building = { id: 9, userId: 2, typeId: 1, name: 'Wache Nord', lat: 52, lon: 13 }
    game.apply({ type: 'alliance.updated', at, data: alliance(3) })
    await vi.waitFor(() => expect(map).toHaveBeenCalledTimes(1))
    game.apply({ type: 'alliance.updated', at, data: alliance(4) })
    expect(map).toHaveBeenCalledTimes(1)
    game.apply({ type: 'alliance.building', at, data: building })
    expect(game.memberBuildings.get(9)?.name).toBe('Wache Nord')
    game.apply({ type: 'alliance.buildingRemoved', at, data: { id: 9 } })
    expect(game.memberBuildings.size).toBe(0)
    game.apply({ type: 'alliance.building', at, data: building })
    game.apply({ type: 'alliance.updated', at, data: alliance(5, { members: [] }) })
    await vi.waitFor(() => expect(game.memberBuildings.size).toBe(0))
  })

  it('reloads everything when the membership changes', async () => {
    const state = vi.spyOn(api, 'state').mockRejectedValue(new Error('offline'))
    const game = signedIn()
    game.phase = 'game'
    game.apply({ type: 'alliance.membership', at, data: {} })
    await Promise.resolve()
    expect(state).toHaveBeenCalledTimes(1)
  })
})
