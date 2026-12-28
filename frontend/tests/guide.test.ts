import { readdirSync, readFileSync } from 'node:fs'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { api, ApiError } from '@/lib/api'
import { doneKey, GOALS, skipKey } from '@/lib/goals'
import { basicHints, type Box, CLOSE_HINT, hintKey, LESSONS, NEXT_LESSONS, placeBubble } from '@/lib/guide'
import { picture, PICTURE_NAMES } from '@/lib/pictures'
import { tourChapters } from '@/lib/tour'
import type { TutorialStep } from '@/lib/tutorial'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { addEventListener: () => {} })

const STEPS: TutorialStep[] = ['station', 'build', 'vehicle', 'wait', 'alarm', 'work', 'scene', 'transport']
const basics = STEPS.flatMap((s) => [...basicHints(s, false), ...basicHints(s, true), ...basicHints(s, true, true)])
const all = [...basics, ...LESSONS.flatMap((l) => l.steps.flat()), CLOSE_HINT]

describe('Hinweise', () => {
  it('zeigen nur auf Stellen, die es in der Oberfläche gibt', () => {
    const source = readdirSync('src/components').map((f) => readFileSync(`src/components/${f}`, 'utf8')).join('\n')
    const known = new Set<string>()
    for (const [attribute] of source.matchAll(/(?<=[ -])guide="[^"]*"/g)) for (const [word] of attribute.matchAll(/[a-z]+(-[a-z]+)*/g)) known.add(word)
    const missing = new Set(all.map((h) => h.target).filter((t) => !known.has(t) && !/^(tab|panel)-/.test(t)))
    expect([...missing]).toEqual([])
    const tabs = readFileSync('src/components/BuildingDialog.vue', 'utf8')
    const panels = readFileSync('src/components/Dashboard.vue', 'utf8') + readFileSync('src/lib/layout.ts', 'utf8')
    for (const { target } of all) {
      if (target.startsWith('tab-')) expect(tabs).toContain(`key: '${target.slice(4)}'`)
      if (target.startsWith('panel-')) expect(panels).toContain(`key: '${target.slice(6)}'`)
    }
  })

  it('erklären in jedem Schritt einer Lektion zuerst das Ziel', () => {
    for (const lesson of LESSONS) for (const step of lesson.steps) {
      expect(step[0]!.info).toBe(true)
      expect(step.slice(1).every((h) => !h.info)).toBe(true)
    }
  })

  it('haben Bilder ohne Rechenfehler', () => {
    for (const name of PICTURE_NAMES) expect(picture(name)).not.toMatch(/undefined|NaN/)
    expect(new Set(tourChapters().map((c) => c.picture)).size).toBeGreaterThan(10)
  })

  it('verdecken kleine Ziele nie', () => {
    const size = { width: 330, height: 260 }
    for (const view of [{ width: 1280, height: 800 }, { width: 390, height: 844 }]) {
      for (let x = 0; x < view.width - 60; x += 40) for (let y = 0; y < view.height - 40; y += 40) {
        const target: Box = { x, y, width: 60, height: 40 }
        const at = placeBubble(target, { ...size, width: Math.min(330, view.width - 20) }, view)
        const w = Math.min(330, view.width - 20)
        expect(at.x < x + 60 && at.x + w > x && at.y < y + 40 && at.y + size.height > y, `${view.width} ${x} ${y}`).toBe(false)
        expect(at.x >= 0 && at.y >= 0 && at.y + size.height <= view.height).toBe(true)
      }
    }
  })
})

describe('Ziele', () => {
  it('zeigen auf vorhandene Lektionen und passen zu den Regeln des Servers', () => {
    const lessons = NEXT_LESSONS.map((l) => l.key)
    for (const goal of GOALS) {
      expect(goal.lesson ? lessons.includes(goal.lesson) : !!goal.open).toBe(true)
      expect(PICTURE_NAMES).toContain(goal.picture)
      expect(skipKey(goal.key)).toMatch(/^[a-z]{2,20}$/)
      expect(doneKey(goal.key)).toMatch(/^[a-z]{2,20}$/)
    }
    // Im Konto ist Platz für 30 Einträge.
    expect(LESSONS.length + GOALS.length).toBeLessThanOrEqual(30)
  })
})

describe('Ablauf', () => {
  const saved = () => useGame().me as unknown as { settings: { lessons: string[]; learning: boolean } }
  const settings = (change = {}) => ({ tutorial: true, setup: false, learning: true, lessons: [] as string[], ...change })
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.spyOn(api, 'saveSettings').mockImplementation(async (s) => ({ id: 7, settings: s }) as never)
  })

  it('führt von der Auswahl zum ersten Einsatz und merkt sich Gelesenes', async () => {
    const game = useGame()
    game.phase = 'game'
    game.me = { id: 7, settings: settings() } as never
    const guide = useGuide()
    expect(guide.hints.map((h) => h.target)).toEqual(['start-first', 'bar-start', 'close'])
    game.dialog = { kind: 'help' }
    expect(guide.hints).toEqual([])
    game.dialog = null
    game.placing = { kind: 'building', name: 'x', type: {}, alliance: false } as never
    const search = guide.hints.find((h) => h.info)!
    expect(search.target).toBe('place-search')
    guide.advance(search)
    expect(guide.hints.map(hintKey)).not.toContain(hintKey(search))
    game.placing = null
    game.buildings = new Map([[1, { id: 1, slots: 1, constructions: [] }]]) as never
    game.vehicles = new Map([[2, { id: 2, status: 2 }]]) as never
    await nextTick()
    // Beim Warten auf den ersten Einsatz kommt die Führung über den Bildschirm.
    expect(guide.lesson?.key).toBe('screen')
    while (guide.lesson) guide.advance(guide.hints[0]!)
    await nextTick()
    expect(guide.lesson).toBeUndefined()
  })

  it('nennt danach immer das nächste Ziel und feiert erreichte', async () => {
    const game = useGame()
    game.phase = 'game'
    game.world = { ...game.world, features: { ...game.world.features, emergencyCalls: true } }
    game.me = { id: 7, settings: settings({ tutorial: false, lessons: ['screen'], simple: true, calls: 'NONE' }) } as never
    const guide = useGuide()
    game.buildings = new Map([[1, { id: 1, slots: 1, constructions: [] }]]) as never
    await nextTick()
    expect(guide.next?.key).toBe('slot')
    // Die Lektion allein genügt nicht, erst der Ausbau zählt.
    guide.start('expand')
    while (guide.lesson) guide.advance(guide.hints[0]!)
    await vi.waitFor(() => expect(saved().settings.lessons).toContain('expand'))
    expect(guide.next?.key).toBe('slot')
    expect(game.cheer).toBeUndefined()
    game.buildings = new Map([[1, { id: 1, slots: 2, constructions: [] }]]) as never
    await nextTick()
    expect(guide.next?.key).toBe('vehicle')
    expect(game.cheer?.text).toContain('Kaufe ein zweites Fahrzeug')
    // Eine Werbung endet von selbst, das Ziel bleibt trotzdem geschafft.
    await vi.waitFor(() => expect(saved().settings.lessons).toContain('doneslot'))
    const base = { id: 1, slots: 2, constructions: [] }
    game.buildings = new Map([[1, { ...base, campaign: { kind: 'PAID' } }]]) as never
    await vi.waitFor(() => expect(saved().settings.lessons).toContain('donestaff'))
    game.buildings = new Map([[1, base]]) as never
    await nextTick()
    expect(guide.goals.find((g) => g.key === 'staff')!.reached).toBe(true)
    for (const goal of GOALS.slice(1).filter((g) => g.key !== 'staff')) {
      expect(guide.next?.key).toBe(goal.key)
      await guide.skip(goal.key)
    }
    expect(guide.next).toBeUndefined()
    expect(saved().settings.learning).toBe(false)
  })

  it('zeigt ohne Discord-Verknüpfung die Seite zum Verknüpfen', async () => {
    const game = useGame()
    vi.spyOn(api, 'config').mockResolvedValue({} as never)
    vi.spyOn(api, 'state').mockRejectedValue(new ApiError(403, 'Verknüpfe zuerst dein Discord-Konto.', false, true))
    await game.start()
    expect(game.phase).toBe('discord')
  })
})
