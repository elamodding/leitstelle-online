import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { arrange, defaultLayout, dropTarget, float, GAP, HEADER, move, normalize, only, PRESETS, raise, resize, revealed, stretch, WINDOWS, zoneOf, type Rect } from '@/lib/layout'
import type { Layout, PlayerSettings, Profile, PublicConfig } from '@/lib/types'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { addEventListener: () => {}, cookie: '', activeElement: null })

const [WIDTH, HEIGHT] = [1400, 840]
const standard = defaultLayout()
const overlap = (a: Rect, b: Rect) => a.x < b.x + b.width - 0.01 && b.x < a.x + a.width - 0.01 && a.y < b.y + b.height - 0.01 && b.y < a.y + a.height - 0.01

describe('Anordnung der Fenster', () => {
  it.each(PRESETS.filter((p) => !p.layout.floating.length).map((p) => [p.key, p.layout] as const))('füllt die Fläche ohne Überschneidung: %s', (_, layout) => {
    for (const [width, height] of [[1100, 560], [WIDTH, HEIGHT], [2500, 1300]] as const) {
      const { map, windows } = arrange(layout, width, height)
      const rects = [map, ...Object.values(windows)]
      expect(rects).toHaveLength(WINDOWS.length + 1)
      rects.forEach((a, i) => {
        expect(Math.min(a.x, a.y)).toBeGreaterThanOrEqual(0)
        expect(a.x + a.width).toBeLessThanOrEqual(width + 0.01)
        expect(a.y + a.height).toBeLessThanOrEqual(height + 0.01)
        rects.slice(i + 1).forEach((b) => expect(overlap(a, b)).toBe(false))
      })
      expect(map.width).toBeGreaterThanOrEqual(319)
    }
  })

  it('ergänzt fehlende Fenster und lässt unbekannte und doppelte weg', () => {
    const raw = { ...standard, left: [], right: [{ key: 'chat', size: 2, collapsed: false }, { key: 'wetter', size: 1, collapsed: false }], hidden: ['chat', 'radio'] } as unknown as Layout
    const layout = normalize(raw)
    expect(layout.left.map((s) => s.key)).toEqual(['missions'])
    expect(layout.right.map((s) => s.key)).toEqual(['chat', 'stations'])
    expect(layout.hidden).toEqual(['radio'])
    expect(normalize(null)).toEqual(standard)
  })

  it('verschiebt, blendet aus und holt zurück, ohne die Vorlage zu ändern', () => {
    const below = move(standard, 'radio', 'bottom')
    expect(zoneOf(below, 'radio')).toBe('bottom')
    expect(arrange(below, WIDTH, HEIGHT).map.height).toBeLessThan(HEIGHT)
    const gone = move(below, 'radio')
    expect(gone.hidden).toEqual(['radio'])
    expect(arrange(gone, WIDTH, HEIGHT).windows.radio).toBeUndefined()
    expect(move(gone, 'radio', 'left', 0).left.map((s) => s.key)).toEqual(['radio', 'missions'])
    expect(standard).toEqual(PRESETS[0]!.layout)
  })

  it('zeigt eingeklappte Fenster nur als Titelzeile', () => {
    expect(arrange(standard, WIDTH, HEIGHT).windows.chat!.height).toBe(HEADER)
    const all = normalize({ ...standard, hidden: ['missions'], left: [] })
    expect(revealed(all).left.map((s) => s.key)).toEqual(['missions'])
  })

  it('ändert Größen, aber nicht über die Grenzen', () => {
    const at = (l: Layout) => arrange(l, WIDTH, HEIGHT)
    expect(at(resize(standard, { zone: 'left' }, 60, WIDTH, HEIGHT)).windows.missions!.width).toBe(430)
    expect(at(resize(standard, { zone: 'right' }, 60, WIDTH, HEIGHT)).windows.stations!.width).toBe(310)
    expect(at(resize(standard, { zone: 'left' }, 5000, WIDTH, HEIGHT)).map.width).toBeGreaterThanOrEqual(320)
    const before = at(standard).windows
    const taller = at(resize(standard, { zone: 'right', pair: ['stations', 'radio'] }, 50, WIDTH, HEIGHT)).windows
    expect(taller.stations!.height).toBeCloseTo(before.stations!.height + 50, 0)
    expect(taller.radio!.height).toBeCloseTo(before.radio!.height - 50, 0)
    expect(at(resize(standard, { zone: 'right', pair: ['stations', 'radio'] }, 5000, WIDTH, HEIGHT)).windows.radio!.height).toBeGreaterThan(80)
  })

  it('erkennt den Rand, an dem ein Fenster abgelegt wird', () => {
    const target = (x: number, y: number) => dropTarget(standard, 'radio', x, y, WIDTH, HEIGHT)
    const { map } = arrange(standard, WIDTH, HEIGHT)
    expect(target(20, 20)).toEqual({ zone: 'left', index: 0 })
    expect(target(20, HEIGHT - 20)).toEqual({ zone: 'left', index: 1 })
    expect(target(WIDTH - 20, HEIGHT - 5)).toEqual({ zone: 'right', index: 2 })
    expect(target(map.x + map.width / 2, HEIGHT - GAP)).toEqual({ zone: 'bottom', index: 0 })
    expect(target(map.x + map.width / 2, 200)).toBeUndefined()
  })

  it('legt Fenster frei über die Karte, auch auf einem kleineren Bildschirm ganz im Bild', () => {
    const free = float(standard, 'radio', { x: 700, y: 500, width: 420, height: 300 }, WIDTH, HEIGHT)
    expect(zoneOf(free, 'radio')).toBe('floating')
    expect(free.right.map((s) => s.key)).toEqual(['stations', 'chat'])
    expect(arrange(free, WIDTH, HEIGHT).windows.radio).toEqual({ x: 700, y: 500, width: 420, height: 300 })
    const small = arrange(float(free, 'radio', { x: 1390, y: 830, width: 420, height: 300 }, WIDTH, HEIGHT), 1100, 560).windows.radio!
    expect(small.x + small.width).toBeLessThanOrEqual(1100)
    expect(small.y + small.height).toBeLessThanOrEqual(560)
    expect(move(free, 'radio', 'left').floating).toEqual([])
    expect(normalize(free)).toEqual(free)
    expect(normalize({ ...standard, floating: undefined } as unknown as Layout)).toEqual(standard)
  })

  it('zieht freie Fenster an jeder Kante und holt sie nach vorn', () => {
    const free = PRESETS.find((p) => p.key === 'free')!.layout
    const at = (l: Layout) => arrange(l, WIDTH, HEIGHT).windows.stations!
    const before = at(free)
    const wider = at(stretch(free, 'stations', 'w', -80, 0, WIDTH, HEIGHT))
    expect(wider.width).toBe(before.width + 80)
    expect(wider.x + wider.width).toBeCloseTo(before.x + before.width, 0)
    expect(at(stretch(free, 'stations', 'ne', -5000, 5000, WIDTH, HEIGHT))).toMatchObject({ width: 260, height: 140 })
    expect(at(stretch(free, 'stations', 'se', 5000, 5000, WIDTH, HEIGHT)).x).toBe(before.x)
    expect(raise(free, 'missions').floating.at(-1)!.key).toBe('missions')
    expect(raise(free, 'radio')).toBe(free)
  })

  it('lässt in der einfachen Ansicht Fenster weg und verschiebt trotzdem die richtige Grenze', () => {
    const seen = only(standard, ['missions', 'stations', 'chat'])
    expect(Object.keys(arrange(seen, WIDTH, HEIGHT).windows)).toEqual(['missions', 'stations', 'chat'])
    const chosen = move(standard, 'chat', 'left')
    const less = only(chosen, ['missions', 'stations', 'chat'])
    const moved = resize({ ...chosen, left: chosen.left.map((s) => ({ ...s, collapsed: false })) }, { zone: 'left', pair: ['missions', 'chat'] }, 40, WIDTH, HEIGHT, { ...less, left: less.left.map((s) => ({ ...s, collapsed: false })) })
    expect(moved.left[0]!.size).toBeGreaterThan(moved.left[1]!.size / 2)
    expect(moved.right).toEqual(chosen.right)
  })
})

describe('Neue Version', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('wird beim nächsten Verbindungsaufbau erkannt', async () => {
    const config = vi.spyOn(api, 'config').mockResolvedValue({ version: '1' } as PublicConfig)
    const game = useGame()
    game.dialog = { kind: 'layout' }
    await game.checkVersion()
    await game.checkVersion()
    expect(game.outdated).toBe(false)
    config.mockResolvedValue({ version: '2' } as PublicConfig)
    await game.checkVersion()
    expect(game.outdated).toBe(true)
  })

  it('speichert Einstellungen nacheinander und die Anordnung nur auf Wunsch', async () => {
    const game = useGame()
    game.me = { id: 1, settings: { tutorial: true, lessons: [], layout: standard } } as unknown as Profile
    const sent: PlayerSettings[] = []
    vi.spyOn(api, 'saveSettings').mockImplementation(async (settings) => {
      sent.push(settings)
      return { id: 1, settings: { ...settings, layout: settings.layout ?? standard } } as unknown as Profile
    })
    await Promise.all([game.saveSettings({ tutorial: false }), game.saveSettings({ layout: PRESETS[1]!.layout })])
    expect(sent[0]!.layout).toBeUndefined()
    expect(sent[1]).toMatchObject({ tutorial: false, layout: PRESETS[1]!.layout })
  })

  it('zeigt auch ohne Angaben des Servers eine Zahl', () => {
    expect(useGame().maxMissions).toBe(0)
  })

  it('zählt die Plätze aus Erweiterungen wie der Server mit', () => {
    const game = useGame()
    game.world = { ...game.world, limits: { ...game.limits, missionsPerStation: 4, vehiclesPerExtra: 5 } }
    game.buildingTypes = [{ id: 3, extensions: [{ key: 'gebiet-1', extraMissions: 2 }, { key: 'gebiet-2', extraMissions: 2 }] }] as unknown as typeof game.buildingTypes
    game.buildings = new Map([[1, { id: 1, typeId: 3, slots: 2, extensions: ['gebiet-1'], constructions: [] }]]) as unknown as typeof game.buildings
    expect(game.stationLimit(1)).toBe(6)
    expect(game.maxMissions).toBe(6)
  })
})
