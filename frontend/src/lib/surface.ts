import type L from 'leaflet'
import type { Camera } from './camera'
import { Painter, STRIDE, type FromPainter, type Numbers, type Stamp, type ToPainter } from './painter'
import { type Figure, type Made, Stamps, surface } from './stamps'

/** Mehr Bildpunkte bringt ein gewöhnlicher Bildschirm nicht, darüber wird das Bild etwas gröber. */
const MOST_PIXELS = 15_000_000
/**
 * Echte Bildpunkte je Maß für eine Karte dieser Größe. Es zählt nur, was zu sehen ist: Ringsum gibt es Kacheln nur, wo auch etwas steht.
 *
 * @param finest mehr soll es nie sein
 */
export const sharpnessFor = (width: number, height: number, finest: number) => Math.min(finest, Math.sqrt(MOST_PIXELS / (width * height)))
/** So viele Bilder dürfen unterwegs sein. Kommt der Maler nicht nach, bekommt er weniger statt immer später. */
const MOST_PENDING = 2
/** Kantenlänge einer Kachel in echten Bildpunkten. */
const SIDE = 384
/** So viele leere Kacheln bleiben für später liegen. */
const MOST_SPARE = 24
/** So viele Prüfungen nacheinander ohne ein einziges fertiges Bild, dann hängt der Maler. Das sind rund fünf Sekunden. */
const STUCK = 25
/** Vor dem ersten Bild muss er vielleicht noch laden. */
const LOADING = 100
/** Wer so viele Bilder geliefert hat, kann es grundsätzlich und bekommt nach einem Absturz noch eine Gelegenheit. */
const PROVEN = 500

/** Fester Punkt der Karte bei einer Zoomstufe, von dem aus die Kacheln zählen. Solange er gilt, bleibt ihr Inhalt beim Verschieben richtig. */
interface Anchor { zoom: number; ratio: number; column: number; row: number }
interface Tile {
  canvas: HTMLCanvasElement
  visible: boolean
  /** Was zuletzt dafür bestellt war. Steht alles noch genauso da, braucht es kein neues Bild. */
  anchor?: Anchor
  data: Numbers
  count: number
  /** Was gerade zusammenkommt. */
  next: Numbers
  size: number
}
interface Order { anchor: Anchor; serial: number; painted: Tile[]; filled: Set<Tile>; void?: boolean }

/**
 * Eine durchsichtige Fläche über der Karte, in Kacheln wie die Karte selbst. Es gibt nur Kacheln, auf denen etwas zu sehen ist, und neu
 * gemalt wird nur, wo sich etwas geändert hat.
 */
export class Surface {
  private readonly box = document.createElement('div')
  private tiles = new Map<string, Tile>()
  private shown?: Anchor
  private anchor?: Anchor
  private sent: Order[] = []
  private spare: Numbers[] = []
  private style = ''
  /** Ausschnitt des neuen Bildes: erste Kachel und wie viele. */
  private area = { column: 0, row: 0, columns: 0, rows: 0 }
  /** Zählt die bestellten Bilder. `seen`: Dieses ist gerade zu sehen. */
  serial = 0
  seen = 0
  constructor(private readonly index: number, pane: HTMLElement, private readonly stage: Stage) {
    this.box.className = 'painted'
    this.box.setAttribute('aria-hidden', 'true')
    this.box.style.cssText = 'position: absolute; left: 0; top: 0; width: 0; height: 0; transform-origin: 0 0; pointer-events: none'
    pane.append(this.box)
  }

  get busy() {
    return this.sent.length >= MOST_PENDING
  }
  /** Hier steht nichts, auch wenn vorher schon etwas bestellt war. */
  get blank() {
    return !this.anchor
  }

  /**
   * Beginnt ein neues Bild.
   *
   * @param left  linker Rand in der Kartenebene, ebenso `top`
   * @param ratio echte Bildpunkte je Maß, siehe `sharpnessFor`
   * @returns Weltpunkt dieser Zoomstufe, auf den sich `add` bezieht, und echte Bildpunkte je Maß
   */
  begin(camera: Camera, left: number, top: number, width: number, height: number, ratio: number): { left: number; top: number; ratio: number } {
    const first = (at: number) => Math.floor((at * ratio) / SIDE)
    const [column, row] = [first(camera.x + left), first(camera.y + top)]
    if (this.anchor?.zoom !== camera.zoom || this.anchor.ratio !== ratio) this.anchor = { zoom: camera.zoom, ratio, column, row }
    this.area = { column: column - this.anchor.column, row: row - this.anchor.row, columns: first(camera.x + left + width) - column + 1, rows: first(camera.y + top + height) - row + 1 }
    for (const tile of this.tiles.values()) tile.size = 0
    return { left: (column * SIDE) / ratio, top: (row * SIDE) / ratio, ratio }
  }

  /**
   * @param figure was zu sehen ist, in welchem Zustand
   * @param x      Mitte in echten Bildpunkten ab dem Punkt aus `begin`
   * @param pixel  echte Bildpunkte je Maß
   * @returns das gezeichnete Bild, falls es schon eines gibt. Es kann ein Ersatz sein, siehe `fits`
   */
  add(figure: Figure, state: number, x: number, y: number, degrees: number, pixel: number, now: number, alpha = 1, width = 1): Made | undefined {
    const made = this.stage.stamps.of(figure, state, pixel, now, this.stage.hurried)
    if (!made) return undefined
    const size = pixel / made.pixel
    const reach = made.reach * size
    const { columns, rows } = this.area
    // Auf ganzen Bildpunkten bleibt jedes Zeichen scharf.
    const [px, py] = [Math.round(x), Math.round(y)]
    const [west, east] = [Math.max(0, Math.floor((px - reach) / SIDE)), Math.min(columns - 1, Math.floor((px + reach) / SIDE))]
    const [north, south] = [Math.max(0, Math.floor((py - reach) / SIDE)), Math.min(rows - 1, Math.floor((py + reach) / SIDE))]
    for (let row = north; row <= south; row++) for (let column = west; column <= east; column++) {
      const tile = this.tileAt(column + this.area.column, row + this.area.row)
      let at = tile.size++ * STRIDE
      if (at + STRIDE > tile.next.length) {
        const more = new Float32Array(tile.next.length * 2)
        more.set(tile.next)
        tile.next = more
      }
      const { next } = tile
      next[at++] = made.id
      next[at++] = px - column * SIDE
      next[at++] = py - row * SIDE
      next[at++] = degrees
      next[at++] = size * width
      next[at++] = size
      next[at] = alpha
    }
    return made
  }

  private tileAt(column: number, row: number): Tile {
    const key = `${column}:${row}`
    let tile = this.tiles.get(key)
    if (!tile) {
      const canvas = document.createElement('canvas')
      canvas.style.cssText = 'position: absolute; display: none'
      this.box.append(canvas)
      tile = { canvas, visible: false, data: new Float32Array(16 * STRIDE), count: 0, next: new Float32Array(16 * STRIDE), size: 0 }
      this.tiles.set(key, tile)
      Object.assign(canvas.dataset, { column, row })
    }
    return tile
  }

  /** Schickt alles zum Maler, was sich geändert hat. */
  finish() {
    const anchor = this.anchor!
    const order: Order = { anchor, serial: ++this.serial, painted: [], filled: new Set() }
    let count = 0
    for (const tile of this.tiles.values()) {
      if (!tile.size) continue
      order.filled.add(tile)
      if (tile.anchor === anchor && tile.count === tile.size && same(tile.data, tile.next, tile.size * STRIDE)) continue
      order.painted.push(tile)
      count += tile.size
    }
    const last = this.sent[this.sent.length - 1]
    if (!order.painted.length) {
      // Nur leer gewordene Kacheln verschwinden, aber nicht vor dem, was noch unterwegs ist.
      if (last) this.sent.push(order)
      else this.show(order)
      return
    }
    let data = this.spare.pop()
    if (!data || data.length < count * STRIDE) data = new Float32Array(Math.max(1024, count * STRIDE * 2))
    const counts: number[] = []
    let at = 0
    for (const tile of order.painted) {
      data.set(tile.next.subarray(0, tile.size * STRIDE), at)
      at += tile.size * STRIDE
      counts.push(tile.size)
      tile.anchor = anchor
      tile.count = tile.size
      ;[tile.data, tile.next] = [tile.next, tile.data]
    }
    this.sent.push(order)
    this.stage.paint(this.index, data, counts)
  }

  /** Nichts mehr zu sehen. */
  clear() {
    this.seen = ++this.serial
    if (!this.shown && !this.sent.length) return
    // Was noch unterwegs ist, zeigte ein Fahrzeug, das es nicht mehr gibt.
    for (const order of this.sent) order.void = true
    this.anchor = this.shown = undefined
    for (const tile of this.tiles.values()) this.toggle(tile, false)
  }

  /** Ein bestelltes Bild ist fertig. */
  receive(pictures: ImageBitmap[], data: Numbers, camera: Camera) {
    this.spare.push(data)
    const order = this.sent.shift()
    if (!order || order.void) for (const picture of pictures) picture.close()
    else {
      order.painted.forEach((tile, i) => tile.canvas.getContext('bitmaprenderer')!.transferFromImageBitmap(pictures[i]!))
      this.show(order, camera)
    }
    // Danach kann noch etwas ohne neues Bild warten.
    while (this.sent[0] && !this.sent[0].painted.length) {
      const next = this.sent.shift()!
      if (!next.void) this.show(next, camera)
    }
  }

  private show({ anchor, serial, filled }: Order, camera = this.stage.camera()) {
    this.seen = serial
    const moved = this.shown !== anchor
    this.shown = anchor
    for (const tile of this.tiles.values()) this.toggle(tile, filled.has(tile))
    if (moved) this.place(camera)
    if (this.tiles.size > filled.size + MOST_SPARE) this.tidy()
  }

  private toggle(tile: Tile, on: boolean) {
    if (!on) tile.anchor = undefined
    if (tile.visible === on) return
    tile.visible = on
    const { style, dataset } = tile.canvas
    style.display = on ? '' : 'none'
    if (!on || !this.shown) return
    const side = SIDE / this.shown.ratio
    Object.assign(style, { left: `${Number(dataset.column) * side}px`, top: `${Number(dataset.row) * side}px`, width: `${side}px`, height: `${side}px` })
  }

  private tidy() {
    const waiting = new Set(this.sent.flatMap((order) => [...order.filled]))
    for (const [key, tile] of this.tiles) {
      if (tile.visible || tile.size || waiting.has(tile)) continue
      tile.canvas.remove()
      this.tiles.delete(key)
    }
  }

  /** Hält das letzte Bild auf der Karte fest, bis das nächste kommt. */
  place({ zoom, x, y }: Camera) {
    if (!this.shown) return
    const { ratio, column, row } = this.shown
    const scale = 2 ** (zoom - this.shown.zoom)
    const [left, top] = [(column * SIDE * scale) / ratio - x, (row * SIDE * scale) / ratio - y]
    // Zwischen zwei Bildpunkten würde alles unscharf.
    const snap = (v: number) => Math.round(v * window.devicePixelRatio) / window.devicePixelRatio
    const style = Math.abs(scale - 1) < 1e-6 ? `translate3d(${snap(left)}px, ${snap(top)}px, 0)` : `translate3d(${left}px, ${top}px, 0) scale(${scale})`
    if (style !== this.style) this.box.style.transform = this.style = style
  }

  /** Malt ohne eigenen Thread direkt auf die Kacheln. */
  paintHere(painter: Painter, data: Numbers, counts: number[]) {
    const order = this.sent.pop()!
    painter.prepare(data, counts.reduce((a, b) => a + b, 0))
    let from = 0
    order.painted.forEach(({ canvas }, i) => {
      if (canvas.width !== SIDE) {
        canvas.width = canvas.height = SIDE
        painter.guard(canvas)
      }
      const context = canvas.getContext('2d')!
      context.setTransform(1, 0, 0, 1, 0, 0)
      context.clearRect(0, 0, SIDE, SIDE)
      painter.paint(context, data, from, (from += counts[i]!))
    })
    this.spare.push(data)
    this.show(order)
  }

  /** Nach einem Ausfall des Malers: neue Kacheln, denn eine alte gehört für immer zu ihrer Art zu malen. */
  renew() {
    for (const { canvas } of this.tiles.values()) canvas.remove()
    this.tiles = new Map()
    this.sent = []
    this.anchor = this.shown = undefined
    this.style = ''
  }
}

function same(a: Numbers, b: Numbers, length: number): boolean {
  for (let i = 0; i < length; i++) if (a[i] !== b[i]) return false
  return true
}

/** Kann der Browser abseits der Seite malen? */
function threaded(): boolean {
  try {
    return typeof Worker !== 'undefined' && typeof OffscreenCanvas !== 'undefined' && !!new OffscreenCanvas(1, 1).getContext('2d')
      && !!document.createElement('canvas').getContext('bitmaprenderer')
  } catch {
    return false
  }
}

/** Alle Flächen einer Karte mit ihrem gemeinsamen Maler und Vorrat an Bildern. */
export class Stage {
  private worker?: Worker
  private local?: Painter
  private readonly surfaces: Surface[] = []
  /** So viele Bilder kamen schon aus dem eigenen Thread. */
  private delivered = 0
  private checked = 0
  private waited = 0
  readonly stamps: Stamps
  /** Mitten im Zoomen entstehen keine Bilder für Größen, die gleich wieder vorbei sind. */
  hurried = false

  /**
   * @param flat    gerade ohne Schatten zeichnen
   * @param changed ein neues Bild liegt bereit
   */
  constructor(private readonly map: L.Map, readonly camera: () => Camera, flat: () => boolean, private readonly changed: () => void) {
    this.stamps = new Stamps((id, stamp) => this.put(id, stamp), (id) => this.drop(id), flat, changed)
    if (threaded()) this.start()
    else this.local = localPainter()
  }

  private start() {
    try {
      this.worker = new Worker(new URL('./painterWorker.ts', import.meta.url), { type: 'module' })
    } catch {
      this.local = localPainter()
      return
    }
    this.worker.onmessage = ({ data: { layer, pictures, data } }: MessageEvent<FromPainter>) => {
      this.delivered++
      this.surfaces[layer]?.receive(pictures, data, this.camera())
    }
    this.worker.onerror = () => this.recover()
  }

  private stop() {
    if (!this.worker) return
    this.worker.onmessage = this.worker.onerror = null
    this.worker.terminate()
    this.worker = undefined
  }

  /** Der Maler lädt nicht, ist abgestürzt, hängt oder hat seine Bilder verloren. Lief er vorher gut, beginnt er neu, sonst malt die Seite selbst. */
  private recover() {
    this.stop()
    this.local = undefined
    const again = this.delivered >= PROVEN
    this.delivered = this.checked = this.waited = 0
    if (again) this.start()
    else this.local = localPainter()
    this.stamps.clear()
    for (const s of this.surfaces) s.renew()
    this.changed()
  }

  /** Räumt auf und merkt, wenn vom Maler nichts mehr kommt. Nur aufrufen, solange die Karte zu sehen ist, etwa fünfmal je Sekunde. */
  check(now: number, kept: () => Set<Figure>) {
    this.stamps.tidy(now, kept)
    this.waited = this.delivered === this.checked && this.surfaces.some((s) => s.busy) ? this.waited + 1 : 0
    this.checked = this.delivered
    if (this.waited >= (this.delivered ? STUCK : LOADING)) this.recover()
  }

  surface(pane: string, zIndex: number): Surface {
    const element = this.map.getPane(pane) ?? this.map.createPane(pane)
    element.style.zIndex = String(zIndex)
    element.style.pointerEvents = 'none'
    const made = new Surface(this.surfaces.length, element, this)
    this.surfaces.push(made)
    return made
  }

  /** @param counts so viele Zeichen gehören der Reihe nach zu jeder Kachel */
  paint(layer: number, data: Numbers, counts: number[]) {
    if (!this.worker) return this.local!.lost ? this.recover() : this.surfaces[layer]!.paintHere(this.local!, data, counts)
    const message: ToPainter = { layer, side: SIDE, data, counts }
    this.worker.postMessage(message, [data.buffer])
  }

  private put(id: number, stamp: Stamp) {
    if (!this.worker) return this.local!.put(id, stamp)
    const message: ToPainter = { put: id, stamp: stamp as ImageBitmap }
    this.worker.postMessage(message, [stamp as ImageBitmap])
  }

  private drop(id: number) {
    if (!this.worker) return this.local?.drop(id)
    this.worker.postMessage({ drop: id } satisfies ToPainter)
  }

  /** Nach jeder Bewegung der Karte, damit nichts hinterherhinkt. */
  place() {
    const camera = this.camera()
    for (const s of this.surfaces) s.place(camera)
  }

  close() {
    this.stop()
    this.stamps.clear()
  }
}
const localPainter = () => new Painter(surface)
