import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import vehicleSeed from '@seed/vehicle-types.json'
import { query } from '@/admin/api'
import { changesOf } from '@/admin/audit'
import { nearest, ticksFor, timeTicks } from '@/lib/scale'
import { compareImport, filterItems, freeKey, keyProblem, parseEntry, parseImport, parseRoute, prepare, stable } from '@/admin/content'
import { FOREVER, formatUntil, fromLocalInput, toLocalInput } from '@/admin/dates'
import { filterMissions, filterVehicles } from '@/admin/live/filter'
import { applyEvent, type SituationState } from '@/admin/live/situation'
import type { ContentData, ContentItem, LiveMission, LiveVehicle } from '@/admin/types'
import { useGame } from '@/game'
import type { Mission } from '@/lib/types'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.mock('@/lib/live', () => ({ connectLive: vi.fn(() => () => {}) }))

const at = '2026-12-23T12:00:00Z'
const mission = (id: number, extra: Partial<LiveMission> = {}) =>
  ({ id, version: 1, userId: 1, owner: 'Anna', keyword: 'Brand', address: 'Weg 1', ...extra }) as LiveMission
const vehicle = (id: number, extra: Partial<LiveVehicle> = {}) =>
  ({ id, version: 1, userId: 1, owner: 'Anna', callsign: `Florian ${id}`, status: 3, ...extra }) as LiveVehicle

describe('situation', () => {
  let state: SituationState
  beforeEach(() => (state = { missions: new Map(), vehicles: new Map() }))

  it('keeps the newest version of a mission', () => {
    expect(applyEvent(state, { type: 'mission', at, data: mission(1, { version: 3 }) })).toBe('missions')
    expect(applyEvent(state, { type: 'mission', at, data: mission(1, { version: 2, keyword: 'alt' }) })).toBeUndefined()
    expect(state.missions.get(1)?.keyword).toBe('Brand')
    expect(applyEvent(state, { type: 'mission.removed', at, data: { id: 1 } })).toBe('missions')
    expect(applyEvent(state, { type: 'mission.removed', at, data: { id: 1 } })).toBeUndefined()
  })
  it('removes vehicles that are back at the station', () => {
    applyEvent(state, { type: 'vehicle', at, data: vehicle(5) })
    expect(state.vehicles.size).toBe(1)
    expect(applyEvent(state, { type: 'vehicle', at, data: vehicle(5, { version: 2, status: 2 }) })).toBe('vehicles')
    expect(state.vehicles.size).toBe(0)
  })
})

describe('situation filter', () => {
  const list = [mission(1), mission(2, { userId: 2, owner: 'Bert', special: 'EVENT' }), mission(3, { allianceId: 9, address: 'Allee' })]
  const none = { text: '', special: false }
  it('combines text, player, alliance and marking', () => {
    const ids = (filter: object) => filterMissions(list, { ...none, ...filter }).map((m) => m.id)
    expect(ids({})).toEqual([1, 2, 3])
    expect(ids({ text: ' allee ' })).toEqual([3])
    expect(ids({ userId: 2 })).toEqual([2])
    expect(ids({ allianceId: 9 })).toEqual([3])
    expect(ids({ special: true })).toEqual([2])
  })
  it('shows helpers on their way to a shown mission', () => {
    const vehicles = [vehicle(1, { userId: 3, owner: 'Carl', missionId: 2 }), vehicle(2, { userId: 3, owner: 'Carl' })]
    expect(filterVehicles(vehicles, { ...none, userId: 2 }, new Set([2])).map((v) => v.id)).toEqual([1])
    expect(filterVehicles(vehicles, { ...none, special: true }, new Set())).toEqual([])
  })
})

describe('audit', () => {
  it('lists only changed fields', () => {
    expect(changesOf({ before: { a: 1, b: 2 }, after: { a: 1, b: 3, c: [1] } })).toEqual([
      { key: 'b', before: '2', after: '3' }, { key: 'c', before: undefined, after: '1' },
    ])
  })
  it('looks into nested objects', () => {
    expect(changesOf({ before: { data: { credits: 1, name: 'a' } }, after: { data: { name: 'a', credits: 2 } } }))
      .toEqual([{ key: 'data.credits', before: '1', after: '2' }])
  })
  it('zeigt auch die letzte Abweichung in einem langen Text', () => {
    const text = (word: string, iban: string) => `${word} ${'Text '.repeat(60)}IBAN ${iban} ${'Ende '.repeat(60)}`
    const [change] = changesOf({ before: { text: text('alt', 'DE11') }, after: { text: text('neu', 'DE22') } })
    expect(change?.before).toContain('DE11')
    expect(change?.after).toContain('DE22')
  })

  it('shows a changed bank account even far behind in a list', () => {
    const ways = (iban: string) => [{ title: 'PayPal', text: '', url: 'https://www.paypal.me/ein-ziemlich-langer-name-des-kontos' }, { title: 'Überweisung', text: `${'Erika Beispiel, '.repeat(12)}IBAN ${iban}`, url: '' }]
    const [change, ...rest] = changesOf({ before: { page: { ways: ways('DE00 1111') } }, after: { page: { ways: ways('DE00 2222') } } })
    expect(rest).toEqual([])
    expect(change!.key).toBe('page.ways.2.text')
    expect(change!.before).toContain('IBAN DE00 1111')
    expect(change!.after).toContain('IBAN DE00 2222')
  })
  it('names every field of an added entry', () => {
    expect(changesOf({ before: { ways: [], goal: null }, after: { ways: [{ title: 'PayPal', url: 'https://paypal.me/x' }], goal: null } })).toEqual([
      { key: 'ways.1.title', before: undefined, after: 'PayPal' }, { key: 'ways.1.url', before: undefined, after: 'https://paypal.me/x' },
    ])
    expect(changesOf({ before: {}, after: { list: [] } })).toEqual([{ key: 'list', before: undefined, after: 'keine' }])
  })
  it('handles plain values and missing sides', () => {
    expect(changesOf({ before: 5, after: 7 })).toEqual([{ key: 'Wert', before: '5', after: '7' }])
    expect(changesOf({})).toEqual([])
    expect(changesOf({ before: { a: 1 } })).toEqual([{ key: 'a', before: '1', after: undefined }])
  })
})

describe('dates', () => {
  it('converts both ways and keeps untouched values exact', () => {
    const iso = '2026-07-01T10:20:42.123Z'
    expect(fromLocalInput(toLocalInput(iso), iso)).toBe(iso)
    expect(fromLocalInput(toLocalInput(iso))).toBe('2026-07-01T10:20:00.000Z')
    expect(fromLocalInput('', iso)).toBeUndefined()
    expect(formatUntil(FOREVER)).toBe('dauerhaft')
  })
})

describe('charts', () => {
  it('finds round ticks that cover the values', () => {
    expect(ticksFor(0, 7)).toEqual([0, 2, 4, 6, 8])
    expect(ticksFor(0, 0)).toEqual([0, 1])
    const flat = ticksFor(5000, 5000)
    expect(flat.length).toBeGreaterThan(1)
    expect(flat.at(-1)! - flat[0]!).toBeGreaterThan(0)
  })
  it('labels days over a week and hours over a day', () => {
    const start = Date.parse(at)
    expect(timeTicks(start, start + 7 * 86_400_000)).toHaveLength(7)
    expect(timeTicks(start, start + 86_400_000).length).toBeLessThanOrEqual(5)
  })
  it('snaps to the nearest value', () => {
    const data = [0, 60, 120].map((s) => ({ at: new Date(Date.parse(at) + s * 1000).toISOString(), value: s }))
    expect(nearest(data, Date.parse(at) + 70_000)).toBe(1)
  })
})

describe('content', () => {
  const item = (key: string, extra: object = {}): ContentItem => ({ key, active: true, used: 0, data: { key, name: key, org: 'fire', ...extra } })
  it('reads the address', () => {
    expect(parseRoute('vehicle-types/hlf-20')).toEqual({ kind: 'vehicle-types', entry: 'hlf-20' })
    expect(parseRoute(undefined)).toEqual({ kind: 'mission-templates' })
  })
  it('filters by text, organisation and state', () => {
    const items = [item('a'), { ...item('b', { org: 'thw' }), active: false }]
    expect(filterItems(items, { q: 'B', org: '', state: '' })).toHaveLength(1)
    expect(filterItems(items, { q: '', org: 'fire', state: 'inactive' })).toHaveLength(0)
  })
  it('recognises unchanged entries regardless of field order', () => {
    const rows = compareImport([item('a'), item('b')], [
      { org: 'fire', name: 'a', key: 'a' }, { key: 'b', name: 'neu', org: 'fire' }, { key: 'c' },
    ])
    expect(rows.map((r) => r.status)).toEqual(['same', 'changed', 'new'])
  })
  it('explains broken files', () => {
    expect(parseImport('[{]')).toHaveProperty('error', expect.stringContaining('Ungültiges JSON'))
    expect(parseImport('{}')).toHaveProperty('error')
    expect(parseImport('[{"key":"a"},{"key":"a"}]')).toHaveProperty('error', 'Der Schlüssel a kommt doppelt vor.')
    expect(parseEntry('vehicle-types', '{"key":"a","allowedBuildings":1}')).toHaveProperty('error')
  })
  it('keeps every seed field when the form opens', () => {
    for (const entry of vehicleSeed as unknown as ContentData[]) {
      expect(prepare('vehicle-types', entry)).toMatchObject(entry)
      expect(stable(parseEntry('vehicle-types', JSON.stringify(entry)))).toBe(stable({ data: entry }))
    }
  })
  it('suggests free keys', () => {
    expect(freeKey('a', ['a-kopie'])).toBe('a-kopie-2')
    expect(keyProblem('neu', [])).toBeDefined()
    expect(keyProblem('Ä', [])).toBeDefined()
    expect(keyProblem('a', ['a'])).toBeDefined()
    expect(keyProblem('a-1', [])).toBeUndefined()
  })
  it('leaves empty search values out of the address', () => {
    expect(query({ q: '', page: 0, before: undefined })).toBe('?page=0')
    expect(query({ q: 'a&b' })).toBe('?q=a%26b')
  })
})

describe('messages from the team', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
    vi.stubGlobal('document', { addEventListener: () => {}, cookie: '' })
  })
  it('shows notices, counts mail and drops deleted missions for good', () => {
    const game = useGame()
    game.apply({ type: 'admin.notice', at, data: { text: 'Hallo' } })
    expect(game.notice).toBe('Hallo')
    game.apply({ type: 'inbox.updated', at, data: { unread: 2 } })
    expect(game.inboxUnread).toBe(2)
    const own = { id: 7, version: 1, keyword: 'Brand', address: 'Weg', ownerId: 1, special: 'ADMIN' } as Mission
    game.apply({ type: 'mission.created', at, data: own })
    expect(game.toasts.at(-1)?.text).toContain('Sondereinsatz')
    game.dialog = { kind: 'mission', id: 7 }
    game.apply({ type: 'mission.deleted', at, data: { id: 7 } })
    game.apply({ type: 'mission.updated', at, data: { ...own, version: 2 } })
    expect(game.missions.size).toBe(0)
    expect(game.dialog).toBeNull()
  })
})
