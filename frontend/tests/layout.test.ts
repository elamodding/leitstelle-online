import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { arrange, defaultLayout, dropTarget, GAP, HEADER, move, normalize, PRESETS, resize, revealed, WINDOWS, zoneOf, type Rect } from '@/lib/layout'
import type { Layout, PlayerSettings, Profile, PublicConfig } from '@/lib/types'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn() }))
vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { addEventListener: () => {}, cookie: '', activeElement: null })

const [WIDTH, HEIGHT] = [1400, 840]
const standard = defaultLayout()
const overlap = (a: Rect, b: Rect) => a.x < b.x + b.width - 0.01 && b.x < a.x + a.width - 0.01 && a.y < b.y + b.height - 0.01 && b.y < a.y + a.height - 0.01

describe('Anordnung der Fenster', () => {
  it.each(PRESETS.map((p) => [p.key, p.layout] as const))('füllt die Fläche ohne Überschneidung: %s', (_, layout) => {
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
    const taller = at(resize(standard, { zone: 'right', pair: [0, 1] }, 50, WIDTH, HEIGHT)).windows
    expect(taller.stations!.height).toBeCloseTo(before.stations!.height + 50, 0)
    expect(taller.radio!.height).toBeCloseTo(before.radio!.height - 50, 0)
    expect(at(resize(standard, { zone: 'right', pair: [0, 1] }, 5000, WIDTH, HEIGHT)).windows.radio!.height).toBeGreaterThan(80)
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
})
