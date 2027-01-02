import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { between, glideShare, worldX, worldY, type Camera } from '@/lib/camera'
import { facingOf, flagsOf } from '@/lib/convoy'
import { BRAKING, EMERGENCY, NIGHT } from '@/lib/figures'
import { Painter, STRIDE, type Numbers } from '@/lib/painter'
import { driveAt, placeAt } from '@/lib/route'
import { signField } from '@/lib/signs'
import type { Figure } from '@/lib/stamps'
import { sharpnessFor, Surface, type Stage } from '@/lib/surface'
import type { Route } from '@/lib/types'

/** Zeichenfläche, die nur mitschreibt, was auf ihr landet. */
function canvas(width = 1, height = 1) {
  const drawn: { from: unknown; args: number[]; alpha: number }[] = []
  const context = {
    globalAlpha: 1, imageSmoothingQuality: '', setTransform: vi.fn<(...to: number[]) => void>(), clearRect: vi.fn<() => void>(),
    drawImage: (from: unknown, ...args: number[]) => void drawn.push({ from, args, alpha: context.globalAlpha }),
  }
  return { width, height, drawn, context, getContext: () => context, addEventListener: vi.fn<(name: string, run: () => void) => void>() }
}
const painting = (target: ReturnType<typeof canvas>) => target.context as unknown as CanvasRenderingContext2D
const figure: Figure = { width: 20, height: 20, paint: () => undefined }

describe('Maler', () => {
  const pages: ReturnType<typeof canvas>[] = []
  const painter = () => new Painter((width, height) => {
    const page = canvas(width, height)
    pages.push(page)
    return page as unknown as HTMLCanvasElement
  }, () => 0)
  const stamp = { width: 20, height: 20 } as HTMLCanvasElement
  const row = (...fields: number[]) => [...fields, ...Array<number>(STRIDE - fields.length).fill(1)]
  beforeEach(() => void (pages.length = 0))

  it('dreht jedes Bild je Richtung nur einmal und kopiert es danach', () => {
    const p = painter()
    const target = canvas()
    p.put(1, stamp)
    // Zweimal dieselbe Richtung, einmal eine andere und einmal eine ganze Umdrehung weiter.
    const data = new Float32Array([...row(1, 50, 60, 90), ...row(1, 70, 60, 90), ...row(1, 90, 60, 10), ...row(1, 90, 60, 450)])
    for (let i = 0; i < 3; i++) {
      p.prepare(data, 4)
      p.paint(painting(target), data, 0, 4)
    }
    expect(pages).toHaveLength(1)
    expect(pages[0]!.drawn).toHaveLength(2)
    expect(target.drawn).toHaveLength(12)
    // Mitte auf 50, 60.
    const [, , , , x, y, width] = target.drawn[0]!.args as [number, number, number, number, number, number, number]
    expect([x + width / 2, y + width / 2]).toEqual([50, 60])
  })

  it('malt je Kachel nur ihren Teil, gespiegelte Rotoren direkt und mit ihrer Deckkraft', () => {
    const p = painter()
    const target = canvas()
    p.put(1, stamp)
    const data = new Float32Array([...row(1, 5, 5, 0), ...row(1, 9, 9, 30, -1, 1, 0.5), ...row(7, 1, 1, 0)])
    p.prepare(data, 3)
    p.paint(painting(target), data, 1, 3)
    expect(target.drawn).toEqual([{ from: stamp, args: [-10, -10], alpha: 0.5 }])
  })
})

describe('Blick der Karte', () => {
  it('rechnet Orte wie Leaflet um', () => {
    expect([worldX(-180), worldX(0), worldX(180)]).toEqual([0, 128, 256])
    expect(worldY(0)).toBeCloseTo(128)
    expect(worldY(85.0511287798)).toBeCloseTo(0, 6)
    expect(worldY(89)).toBeCloseTo(0, 6)
  })

  it('gleitet beim Zoomen gleichmäßig mit den Kacheln', () => {
    expect([glideShare(-5), glideShare(0), glideShare(250), glideShare(900)].map((v) => Math.round(v * 1e6) / 1e6)).toEqual([0, 0, 1, 1])
    expect(glideShare(60)).toBeGreaterThan(0.5)
    const [from, to] = [{ zoom: 10, x: 100, y: 200 }, { zoom: 11, x: 300, y: 500 }]
    expect(between(from, to, 0)).toEqual(from)
    expect(between(from, to, 1)).toEqual(to)
    // Auf halbem Weg ist die Karte anderthalbmal so groß.
    expect(2 ** (between(from, to, 0.5).zoom - 10)).toBeCloseTo(1.5)
    expect(between(from, to, 0.5)).toMatchObject({ x: 200, y: 350 })
  })
})

describe('Fläche über der Karte', () => {
  type Element = ReturnType<typeof canvas> & { style: Record<string, string>; dataset: Record<string, unknown>; children: Element[]; gone: boolean; append: (child: Element) => void; remove: () => void; setAttribute: () => void; className: string }
  const element = (): Element => {
    const made: Element = Object.assign(canvas(), {
      style: {}, dataset: {}, children: [] as Element[], gone: false, className: '', setAttribute: () => undefined,
      append: (child: Element) => void made.children.push(child), remove: () => void (made.gone = true),
      getContext: () => ({ transferFromImageBitmap: () => undefined }) as never,
    })
    return made
  }
  const orders: { data: Numbers; counts: number[] }[] = []
  let camera: Camera
  let box: Element
  function make() {
    const pane = element()
    const stage = {
      hurried: false, camera: () => camera, stamps: { of: () => ({ id: 3, pixel: 1, reach: 14 }) },
      paint: (_: number, data: Numbers, counts: number[]) => void orders.push({ data, counts }),
    } as unknown as Stage
    const made = new Surface(0, pane as unknown as HTMLElement, stage)
    box = pane.children[0]!
    return made
  }
  const shot = (on: Surface, spots: [number, number][]) => {
    const { left, top } = on.begin(camera, 0, 0, 1000, 700, 1)
    for (const [x, y] of spots) on.add(figure, 0, x - left, y - top, 0, 1, 0)
    on.finish()
  }
  const answer = (on: Surface) => {
    const { data, counts } = orders.shift()!
    on.receive(counts.map(() => ({ close: () => undefined }) as ImageBitmap), data, camera)
  }
  const visible = () => box.children.filter((c) => c.style.display !== 'none')
  beforeEach(() => {
    orders.length = 0
    camera = { zoom: 12, x: 768, y: 768 }
    vi.stubGlobal('document', { createElement: element })
    vi.stubGlobal('window', { devicePixelRatio: 1 })
  })
  afterEach(() => void vi.unstubAllGlobals())

  it('malt nur Kacheln, auf denen etwas ist, und ein Zeichen auf der Grenze auf beiden', () => {
    const on = make()
    shot(on, [[800, 800], [1152, 900]])
    expect(orders[0]!.counts).toEqual([2, 1])
    answer(on)
    expect(visible()).toHaveLength(2)
    expect(on.seen).toBe(1)
  })

  it('bestellt nichts, solange sich nichts bewegt, sonst nur die betroffene Kachel', () => {
    const on = make()
    shot(on, [[800, 800], [1300, 900]])
    answer(on)
    shot(on, [[800, 800], [1300, 900]])
    expect(orders).toHaveLength(0)
    expect(on.seen).toBe(2)
    shot(on, [[800, 800], [1301, 900]])
    expect(orders[0]!.counts).toEqual([1])
    expect([...orders[0]!.data.slice(0, 3)]).toEqual([3, 1301 - 1152, 900 - 768])
  })

  it('hält die Kacheln beim Verschieben und Zoomen auf der Karte fest', () => {
    const on = make()
    shot(on, [[800, 800]])
    answer(on)
    expect(box.style.transform).toBe('translate3d(0px, 0px, 0)')
    on.place({ zoom: 12, x: 800, y: 790 })
    expect(box.style.transform).toBe('translate3d(-32px, -22px, 0)')
    on.place({ zoom: 13, x: 1536, y: 1536 })
    expect(box.style.transform).toBe('translate3d(0px, 0px, 0) scale(2)')
  })

  it('zeigt nach dem Leeren nichts, was noch unterwegs war', () => {
    const on = make()
    shot(on, [[800, 800]])
    answer(on)
    shot(on, [[810, 800]])
    on.clear()
    answer(on)
    expect(visible()).toHaveLength(0)
    shot(on, [[820, 800]])
    answer(on)
    expect(visible()).toHaveLength(1)
  })

  it('bleibt auf jedem üblichen Bildschirm ganz scharf', () => {
    expect(sharpnessFor(2560, 1300, 2)).toBe(2)
    expect(sharpnessFor(3840, 2000, 1)).toBe(1)
    expect(sharpnessFor(5120, 2800, 3)).toBeCloseTo(1.02, 2)
  })

  it('schickt bei einem langsamen Gerät nicht immer mehr Bilder hinterher', () => {
    const on = make()
    shot(on, [[800, 800]])
    expect(on.busy).toBe(false)
    shot(on, [[801, 800]])
    expect(on.busy).toBe(true)
    answer(on)
    expect(on.busy).toBe(false)
  })
})

describe('Ruhende Zeichen', () => {
  const surface = () => ({
    busy: false, added: [] as number[][], finished: 0,
    begin: ({ x, y }: Camera, left: number, top: number, _w: number, _h: number, ratio: number) => ({ left: x + left, top: y + top, ratio }),
    add(...args: number[]) { this.added.push(args); return { pixel: 1, partial: false } },
    finish() { this.finished++ }, clear: () => undefined,
  })
  const camera: Camera = { zoom: 0, x: 0, y: 0 }
  const sign = (name: string, lon: number, rank = 0) => ({ marker: name as never, lat: 0, lon, figure, half: 10, rank })

  it('zeichnet erst neu, wenn die Karte über den Rand hinaus ist oder sich etwas ändert', () => {
    const on = surface()
    const field = signField(on as unknown as Surface)
    field.set([sign('a', 0)])
    const draw = (left: number) => field.draw(camera, left, 0, 200, 200, 1, 0, false)
    for (const left of [0, 20, -40]) draw(left)
    expect(on.finished).toBe(1)
    draw(80)
    expect(on.finished).toBe(2)
    field.touch()
    draw(80)
    expect(on.finished).toBe(3)
  })

  it('zeichnet noch einmal, sobald statt eines Ersatzes das richtige Bild da ist, und nach einem Ausfall des Malers', () => {
    const on = { ...surface(), pixel: 2, blank: false, add() { return { pixel: this.pixel, partial: false } } }
    const field = signField(on as unknown as Surface)
    field.set([sign('a', 0)])
    const draw = () => field.draw(camera, 0, 0, 200, 200, 1, 0, false)
    draw()
    on.pixel = 1
    field.arrived()
    draw()
    expect(on.finished).toBe(2)
    field.arrived()
    draw()
    expect(on.finished).toBe(2)
    on.blank = true
    draw()
    expect(on.finished).toBe(3)
  })

  it('lässt weg, was nicht im Bild ist oder gerade als echtes Zeichen dasteht', () => {
    const on = surface()
    const field = signField(on as unknown as Surface)
    field.set([sign('a', 0), sign('weit weg', 179), { ...sign('b', 10), alone: true }])
    field.draw(camera, 100, 100, 40, 40, 1, 0, false)
    expect(on.added).toHaveLength(1)
  })

  it('trifft mit der Maus das oberste Zeichen und mit dem Finger das nächste', () => {
    const field = signField(surface() as unknown as Surface)
    field.set([sign('oben', 8, 1), sign('unten', 0)])
    const x = worldX(0)
    expect(field.at(camera, x, 128, 0)).toBe('oben')
    expect(field.at(camera, x, 128, 9)).toBe('unten')
    expect(field.at(camera, x - 15, 128, 0)).toBeUndefined()
    expect(field.at(camera, x - 15, 128, 9)).toBe('unten')
    expect([...field.inside(camera, 0, 0, x + 1, 256)]).toEqual(['unten'])
  })
})

describe('Fahrzeug auf der Fläche', () => {
  it('kennt Blaulicht, Bremslicht und Nacht', () => {
    const light = { night: false, still: false, time: 0 }
    expect(flagsOf({ emergency: true, braking: true, flying: false }, light)).toBe(EMERGENCY | BRAKING)
    expect(flagsOf({ emergency: false, braking: false, flying: false }, { ...light, night: true })).toBe(NIGHT)
  })

  it('schaut in Fahrtrichtung und wechselt genau nach Norden nicht hin und her', () => {
    expect([facingOf(90, undefined), facingOf(270, 1), facingOf(2, -1), facingOf(2, 1)]).toEqual([1, -1, -1, 1])
  })

  it('ist genau dort, wo es auch mit Tempo und Bremslicht gerechnet wäre', () => {
    const times = [0, 20_000, 40_000, 60_000]
    const points = times.map((t, i): [number, number] => [11 + (i % 2) / 500, 50 + t / 6_000_000])
    for (const route of [{ distance: 0, timeMs: 60_000, times, points, junctions: [1, 2], emergency: true }, { distance: 0, timeMs: 60_000, times, points }] as Route[]) {
      for (let t = -1000; t <= 61_000; t += 700) {
        const { lat, lon, bearing } = driveAt(route, t)
        expect(placeAt(route, t)).toMatchObject({ lat, lon, bearing })
      }
    }
  })
})
