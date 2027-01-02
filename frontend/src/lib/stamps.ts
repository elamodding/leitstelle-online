import type { Stamp } from './painter'

/** Etwas, das auf der Karte zu sehen ist. Es entsteht einmal je Zustand und Größe und liegt danach als Bild bereit. */
export interface Figure {
  /** Platz bei einfacher Größe, genug für Blaulicht und Schatten. */
  width: number
  height: number
  /** Unschärfe des Schattens bei einfacher Größe, wie `drop-shadow(0 1px …)` im Stylesheet. */
  shadow?: number
  /** Nur dieser Schatten, etwa unter einem Rotor: Er soll hinter dem Rumpf liegen, die Blätter darüber. */
  shade?: boolean
  /** Deckkraft des ganzen Zeichens. */
  opacity?: number
  /**
   * @param c     Ursprung in der Mitte, Maße bei einfacher Größe
   * @param state was gerade leuchtet, siehe `figures.ts`
   * @param pixel echte Bildpunkte je Maß
   * @throws Incomplete wenn ein Bild vom Server fehlt, der Rest ist dann trotzdem gemalt
   */
  paint(c: CanvasRenderingContext2D, state: number, pixel: number): Promise<void> | void
}

export interface Made {
  id: number
  /** Echte Bildpunkte je Maß, für die das Bild entstand. */
  pixel: number
  /** Halbe Diagonale in echten Bildpunkten. */
  reach: number
  used: number
  bytes: number
  /** Ein Bild vom Server fehlte. Später gibt es einen neuen Versuch. */
  partial: boolean
}
/** Ein Teil des Zeichens ließ sich nicht laden. Was schon gemalt ist, gilt trotzdem. */
export class Incomplete extends Error {}
interface Shelf { ready: Made[]; waiting: Set<number> }

/** So viele Bilder entstehen höchstens zugleich, damit die Karte dabei nicht stockt. */
const AT_ONCE = 6
/** Mehr Speicher belegen fertige Bilder nicht dauerhaft. */
const MOST_BYTES = 48_000_000
const TIDY_MS = 4000
const UNUSED_MS = 8000
const RETRY_MS = 30_000
/** Auch wenn hier und da etwas abgerundet wird, ist es dieselbe Größe. */
const SAME = 0.01

/** Genau in dieser Größe und vollständig, nicht nur als Ersatz für kurze Zeit. */
export const fits = ({ pixel, partial }: Made, wanted: number) => !partial && Math.abs(pixel - wanted) < SAME

const SHADOW = 'rgb(0 0 0 / 70%)'
/** `shadowBlur` ist doppelt so weich gemeint wie derselbe Wert in `drop-shadow()`. */
const SHADOW_BLUR = 2

/** Alle fertigen Bilder. Fehlt eines noch, gibt es solange das ähnlichste. */
export class Stamps {
  private shelves = new Map<Figure, Map<number, Shelf>>()
  private queue: { figure: Figure; state: number; pixel: number; shelf: Shelf }[] = []
  private running = 0
  private next = 1
  private bytes = 0
  private tidied = 0
  /** Nach `clear` gilt nichts mehr, was vorher begonnen hat. */
  private round = 0
  constructor(
    private readonly put: (id: number, stamp: Stamp) => void,
    private readonly drop: (id: number) => void,
    /** Gerade keinen Schatten zeichnen, etwa auf schwachen Geräten. */
    private readonly flat: () => boolean,
    private readonly changed: () => void,
  ) {}

  /** @param patient während einer Bewegung nur nehmen, was da ist, außer es gibt noch gar nichts */
  of(figure: Figure, state: number, pixel: number, now: number, patient = false): Made | undefined {
    let states = this.shelves.get(figure)
    if (!states) this.shelves.set(figure, (states = new Map()))
    let shelf = states.get(state)
    if (!shelf) states.set(state, (shelf = { ready: [], waiting: new Set() }))
    let best: Made | undefined
    for (const made of shelf.ready) if (!best || Math.abs(made.pixel - pixel) < Math.abs(best.pixel - pixel)) best = made
    if (best && Math.abs(best.pixel - pixel) < SAME) {
      best.used = now
      if (!best.partial) return best
    }
    const size = Math.round(pixel / SAME)
    if (!(patient && best) && !shelf.waiting.has(size)) {
      shelf.waiting.add(size)
      this.queue.push({ figure, state, pixel, shelf })
      this.work()
    }
    // Lieber kurz das Blaulicht von eben als ein Loch in der Kolonne.
    if (!best) for (const other of states.values()) if (other.ready.length) best = other.ready[other.ready.length - 1]
    if (best) best.used = now
    return best
  }

  clear() {
    this.round++
    for (const states of this.shelves.values()) for (const { ready } of states.values()) for (const { id } of ready) this.drop(id)
    this.shelves = new Map()
    this.queue = []
    this.bytes = 0
  }

  /**
   * Wirft weg, was lange niemand gesehen hat, sobald es zu viel wird.
   *
   * @param kept davon bleibt alles, auch wenn lange niemand danach gefragt hat
   */
  tidy(now: number, kept: () => Set<Figure>) {
    if (now - this.tidied < TIDY_MS) return
    this.tidied = now
    if (this.bytes <= MOST_BYTES) return
    const needed = kept()
    const old = [...this.shelves].filter(([figure]) => !needed.has(figure)).flatMap(([, states]) => [...states.values()].flatMap((shelf) => shelf.ready.map((made) => ({ shelf, made }))))
      .filter(({ made }) => now - made.used > UNUSED_MS).sort((a, b) => a.made.used - b.made.used)
    for (const { shelf, made } of old) {
      if (this.bytes <= MOST_BYTES / 2) return
      this.discard(shelf, made)
      shelf.waiting.delete(Math.round(made.pixel / SAME))
    }
  }

  private discard(shelf: Shelf, made: Made) {
    shelf.ready.splice(shelf.ready.indexOf(made), 1)
    this.bytes -= made.bytes
    this.drop(made.id)
  }

  /** Nach einer Weile darf dieses Bild noch einmal entstehen. */
  private retry(shelf: Shelf, pixel: number) {
    setTimeout(() => {
      shelf.waiting.delete(Math.round(pixel / SAME))
      this.changed()
    }, RETRY_MS)
  }

  private work() {
    while (this.running < AT_ONCE && this.queue.length) {
      const { figure, state, pixel, shelf } = this.queue.shift()!
      const round = this.round
      this.running++
      this.make(figure, state, pixel).then(({ stamp, partial }) => {
        if (round !== this.round) return stamp.close()
        const before = shelf.ready.find((made) => Math.abs(made.pixel - pixel) < SAME)
        if (before) this.discard(shelf, before)
        const made = { id: this.next++, pixel, reach: Math.hypot(stamp.width, stamp.height) / 2, used: performance.now(), bytes: stamp.width * stamp.height * 4, partial }
        this.put(made.id, stamp)
        this.bytes += made.bytes
        shelf.ready.push(made)
        if (partial) this.retry(shelf, pixel)
        this.changed()
      }).catch((e: unknown) => {
        console.error('Zeichen für die Karte:', e)
        this.retry(shelf, pixel)
      }).finally(() => {
        this.running--
        this.work()
      })
    }
  }

  private async make(figure: Figure, state: number, pixel: number): Promise<{ stamp: ImageBitmap; partial: boolean }> {
    // Gerade Maße: Die Mitte liegt dann genau zwischen zwei Bildpunkten, und das Bild lässt sich scharf abmalen.
    const canvas = surface(Math.ceil((figure.width * pixel) / 2) * 2, Math.ceil((figure.height * pixel) / 2) * 2)
    const c = canvas.getContext('2d')!
    c.translate(canvas.width / 2, canvas.height / 2)
    c.scale(pixel, pixel)
    let partial = false
    try {
      await figure.paint(c, state, pixel)
    } catch (e) {
      if (!(e instanceof Incomplete)) throw e
      partial = true
    }
    const shadow = this.flat() ? 0 : figure.shadow
    if (!shadow && !figure.opacity && !figure.shade) return { stamp: await createImageBitmap(canvas), partial }
    const whole = surface(canvas.width, canvas.height)
    const w = whole.getContext('2d')!
    w.globalAlpha = figure.opacity ?? 1
    if (shadow) Object.assign(w, { shadowColor: SHADOW, shadowBlur: shadow * SHADOW_BLUR * pixel, shadowOffsetY: pixel, shadowOffsetX: figure.shade ? canvas.width : 0 })
    if (shadow || !figure.shade) w.drawImage(canvas, figure.shade ? -canvas.width : 0, 0)
    return { stamp: await createImageBitmap(whole), partial }
  }
}

export function surface(width: number, height: number): HTMLCanvasElement {
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  return canvas
}
