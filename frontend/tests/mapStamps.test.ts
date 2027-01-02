import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { drawnRig, EMERGENCY, pinFigure, privateCar, STILL, transferCar } from '@/lib/figures'
import type { Rig } from '@/lib/rig'
import { type Figure, fits, Incomplete, Stamps } from '@/lib/stamps'
import { Stage } from '@/lib/surface'

/** Zeichenfläche, die zu jedem Befehl nur schreibt, dass es ihn gab. */
function canvas() {
  const calls: string[] = []
  const fixed: Record<string, unknown> = { getTransform: () => ({ a: 1, b: 0 }), createRadialGradient: () => ({ addColorStop: () => undefined }) }
  const context = new Proxy(fixed, { get: (known, name: string) => known[name] ?? (() => void calls.push(name)), set: (known, name: string, value) => ((known[name] = value), true), has: () => true })
  const element = {
    width: 300, height: 150, style: {}, dataset: {}, calls, context, getContext: () => context, append: () => undefined, remove: () => undefined,
    setAttribute: () => undefined, addEventListener: () => undefined,
  }
  return element
}
const painting = (target: ReturnType<typeof canvas>) => target.context as unknown as CanvasRenderingContext2D
const settled = () => vi.advanceTimersByTimeAsync(1)
const closed = vi.fn()

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubGlobal('document', { createElement: canvas })
  vi.stubGlobal('window', { devicePixelRatio: 1, matchMedia: () => ({ matches: false }) })
  vi.stubGlobal('createImageBitmap', ({ width, height }: { width: number; height: number }) => Promise.resolve({ width, height, close: closed }))
  closed.mockClear()
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('Fertige Bilder für die Karte', () => {
  const dropped: number[] = []
  const changed = vi.fn()
  const make = () => new Stamps(() => undefined, (id) => void dropped.push(id), () => true, changed)
  beforeEach(() => {
    dropped.length = 0
    changed.mockClear()
  })

  it('versucht es später noch einmal, wenn ein Bild vom Server fehlte', async () => {
    let online = false
    const figure: Figure = { width: 20, height: 20, paint: () => { if (!online) throw new Incomplete('x') } }
    const stamps = make()
    expect(stamps.of(figure, 0, 1, 0)).toBeUndefined()
    await settled()
    const first = stamps.of(figure, 0, 1, 0)!
    expect(fits(first, 1)).toBe(false)
    online = true
    await vi.advanceTimersByTimeAsync(30_000)
    // Gemeldet wird auch das, sonst fragte niemand mehr danach.
    expect(changed).toHaveBeenCalledTimes(2)
    stamps.of(figure, 0, 1, 0)
    await settled()
    expect(fits(stamps.of(figure, 0, 1, 0)!, 1)).toBe(true)
    expect(dropped).toEqual([first.id])
  })

  it('gibt Bilder frei, die nach einem Wechsel der Grafik niemand mehr will', async () => {
    const stamps = make()
    stamps.of({ width: 20, height: 20, paint: () => undefined }, 0, 1, 0)
    stamps.clear()
    await settled()
    expect(closed).toHaveBeenCalledOnce()
    expect(changed).not.toHaveBeenCalled()
  })

  it('wirft bei zu viel Speicher nur weg, was gerade nirgends steht', async () => {
    const [station, old]: Figure[] = [0, 1].map(() => ({ width: 2600, height: 2600, paint: () => undefined }))
    const stamps = make()
    for (const figure of [station!, old!]) stamps.of(figure, 0, 1, 0)
    await settled()
    stamps.tidy(60_000, () => new Set([station!]))
    expect(stamps.of(station!, 0, 1, 60_000)).toBeDefined()
    expect(stamps.of(old!, 0, 1, 60_000)).toBeUndefined()
  })
})

describe('Ausfall des Malers', () => {
  class FakeWorker {
    static all: FakeWorker[] = []
    onmessage?: (e: unknown) => void
    onerror?: () => void
    stopped = false
    constructor() { FakeWorker.all.push(this) }
    postMessage() { /* antwortet nur, wenn der Test es will */ }
    terminate() { this.stopped = true }
  }
  const changed = vi.fn()
  function make() {
    vi.stubGlobal('Worker', FakeWorker)
    vi.stubGlobal('OffscreenCanvas', class { getContext() { return {} } })
    FakeWorker.all = []
    changed.mockClear()
    const pane = { style: {}, append: () => undefined }
    const stage = new Stage({ getPane: () => pane } as never, () => ({ zoom: 0, x: 0, y: 0 }), () => true, changed)
    const on = stage.surface('fleet', 604)
    const figure: Figure = { width: 20, height: 20, paint: () => undefined }
    let x = 50
    const draw = () => {
      on.begin({ zoom: 0, x: 0, y: 0 }, 0, 0, 300, 300, 1)
      const there = on.add(figure, 0, x++, 50, 0, 1, 0)
      on.finish()
      return there
    }
    const answer = () => FakeWorker.all.at(-1)!.onmessage!({ data: { layer: 0, pictures: [{ close: () => undefined }], data: new Float32Array(7) } })
    return { stage, on, draw, answer, check: (times: number) => { for (let i = 0; i < times; i++) stage.check(0, () => new Set()) } }
  }

  it('malt die Seite selbst, wenn er nicht lädt', async () => {
    const { on, draw } = make()
    draw()
    await settled()
    expect(draw()).toBeDefined()
    changed.mockClear()
    FakeWorker.all[0]!.onerror!()
    expect(FakeWorker.all[0]!.stopped).toBe(true)
    expect(FakeWorker.all).toHaveLength(1)
    expect(changed).toHaveBeenCalled()
    expect(on.blank).toBe(true)
    expect(draw()).toBeUndefined()
    await settled()
    expect(draw()).toBeDefined()
    expect(on.seen).toBe(on.serial)
  })

  it('merkt, wenn er hängt, und lässt ihm vor dem ersten Bild mehr Zeit', async () => {
    const { draw, answer, check, on } = make()
    draw()
    await settled()
    for (let i = 0; i < 2; i++) draw()
    expect(on.busy).toBe(true)
    check(30)
    expect(FakeWorker.all[0]!.stopped).toBe(false)
    answer()
    draw()
    check(30)
    expect(FakeWorker.all[0]!.stopped).toBe(true)
  })

  it('beginnt neu, wenn er vorher lange gut lief', async () => {
    const { draw, answer } = make()
    draw()
    await settled()
    for (let i = 0; i < 500; i++) {
      draw()
      answer()
    }
    FakeWorker.all[0]!.onerror!()
    expect(FakeWorker.all).toHaveLength(2)
  })
})

describe('Zeichen der Karte', () => {
  const look = (lights: number) => ({
    image: 'a', ratio: 0.5, right: true, size: 1, cycle: 1600,
    lights: Array.from({ length: lights }, (_, i) => ({ x: 0.5, y: 0.5, size: 0.1, shape: 'ROUND' as const, color: '#00f', pattern: Array.from({ length: 16 }, (_, k) => (k % (i % 5 + 2) ? '0' : '1')).join('') })),
  })
  const fail = class { set src(_: string) { /* kommt nie an */ } decode() { return Promise.reject(new Error('weg')) } }

  it('unterscheidet auch sehr viele Leuchten', async () => {
    vi.stubGlobal('Image', fail)
    const { pieces: [piece] } = drawnRig({ org: 'fire', look: { top: look(40) } as never }, {} as Rig)
    const states = Array.from({ length: 16 }, (_, i) => piece!.state(EMERGENCY, i * 100))
    expect(Math.max(...states)).toBeLessThan(2 ** 31)
    expect(new Set(states).size).toBeGreaterThan(8)
    expect(piece!.state(0, 0)).toBe(0)
    // In Ruhe leuchtet alles. Auch ohne Bild vom Server sind die Leuchten zu sehen.
    const all = canvas()
    await expect(piece!.figure.paint(painting(all), piece!.state(EMERGENCY | STILL, 0), 1)).rejects.toBeInstanceOf(Incomplete)
    expect(all.calls.filter((name) => name === 'roundRect')).toHaveLength(2 * 40)
  })

  it('gibt dem Browser nur reine Bilder, auch wenn das Zeichen auf der Seite in einem Kasten steckt', async () => {
    const shown: string[] = []
    vi.stubGlobal('Image', class { set src(url: string) { shown.push(decodeURIComponent(url)) } decode() { return Promise.resolve() } })
    const pieces = [privateCar(0), transferCar(), ...['lf', 'helicopter', undefined].flatMap((icon) => drawnRig({ org: 'fire', icon, trailer: { key: 'anh-schlauch' }, container: { key: 'ab-ruest' } }, {} as Rig).pieces)]
    for (const { figure } of pieces) await figure.paint(painting(canvas()), 0, 1)
    expect(shown.length).toBeGreaterThan(5)
    for (const url of shown) expect(url).toMatch(/^data:image\/svg\+xml,<svg xmlns="[^"]+"[^<]*<style>.*<\/svg>$/s)
  })

  it('zeigt auch ein eigenes Symbol im Bau als Baustelle', async () => {
    vi.stubGlobal('Image', fail)
    for (const site of [true, false]) {
      const figure = pinFigure({ org: 'fire', custom: 'b', site }, () => false)
      const target = canvas()
      await expect(figure.paint(painting(target), 0, 1)).rejects.toBeInstanceOf(Incomplete)
      expect(figure.opacity).toBe(site ? 0.75 : undefined)
      expect(target.calls.includes('strokeRect')).toBe(site)
    }
  })
})
