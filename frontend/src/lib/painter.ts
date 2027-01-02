/**
 * Malt fertige Bilder auf eine Fläche, Hunderte in einem Durchgang. Läuft in einem eigenen Thread oder, wo der Browser das nicht kann,
 * auf der Seite selbst. Kennt deshalb weder Karte noch Spiel.
 */
type Context = CanvasRenderingContext2D | OffscreenCanvasRenderingContext2D
export type Stamp = ImageBitmap | HTMLCanvasElement | OffscreenCanvas
type MakeCanvas = (width: number, height: number) => HTMLCanvasElement | OffscreenCanvas

/** Felder je Bild: Nummer, Mitte x und y, Drehung in Grad, Größe (Breite, Höhe), Deckkraft. */
export const STRIDE = 7

/** Ein Bild zu drehen kostet ohne Grafikkarte ein Vielfaches vom reinen Kopieren. Jede Richtung entsteht deshalb nur einmal. */
const STEPS = 180
/** Größen in Zwanzigsteln, so wie die Karte ihre Zeichen wachsen lässt. */
const SIZES = 20
const MOST_SIZES = 64
const PAGE = 1024
/** Größeres gibt es nur aus der Nähe, und dort nur ein paar. Das dreht er jedes Mal neu. */
const LARGEST = 256
/** Höchstens so viel Vorrat, 4 MB je Seite. */
const MOST_PAGES = 12
const RENEW_MS = 5000

interface Page { canvas: HTMLCanvasElement | OffscreenCanvas; context: Context; side: number; used: number }
interface Cell { page: Page; x: number; y: number }

export class Painter {
  private readonly stamps = new Map<number, Stamp>()
  private cells = new Map<number, Cell>()
  private pages: Page[] = []
  private renewed = -RENEW_MS
  private found: (Cell | undefined)[] = []
  /** Die Grafikkarte hat ihren Speicher verloren. Was hier liegt, ist seitdem leer, ohne dass es jemand merkt. */
  lost = false
  constructor(private readonly make: MakeCanvas, private readonly now: () => number = () => performance.now()) {}

  guard(canvas: HTMLCanvasElement | OffscreenCanvas) {
    canvas.addEventListener('contextlost', () => (this.lost = true))
  }

  put(id: number, stamp: Stamp) {
    this.stamps.set(id, stamp)
  }

  drop(id: number) {
    const stamp = this.stamps.get(id)
    if (stamp && 'close' in stamp) stamp.close()
    this.stamps.delete(id)
  }

  /** So viele Seiten belegt der Vorrat an gedrehten Bildern. */
  get size() {
    return this.pages.length
  }

  /** Legt fehlende Bilder an, bevor `paint` malt: Im Wechsel müsste der Browser die Vorratsseite jedes Mal sichern. */
  prepare(data: Float32Array, count: number) {
    for (let i = 0; i < count; i++) this.found[i] = this.cellOf(data, i * STRIDE)
  }

  /** Malt die Zeichen von `from` bis vor `to`. */
  paint(context: Context, data: Float32Array, from: number, to: number) {
    context.globalAlpha = 1
    context.setTransform(1, 0, 0, 1, 0, 0)
    let alpha = 1
    for (let i = from; i < to; i++) {
      const at = i * STRIDE
      const opacity = data[at + 6]!
      if (opacity !== alpha) context.globalAlpha = alpha = opacity
      const cell = this.found[i]
      if (cell) {
        const { page: { canvas, side } } = cell
        context.drawImage(canvas, cell.x, cell.y, side, side, Math.round(data[at + 1]! - side / 2), Math.round(data[at + 2]! - side / 2), side, side)
        continue
      }
      const stamp = this.stamps.get(data[at]!)
      if (!stamp) continue
      turn(context, data[at + 1]!, data[at + 2]!, data[at + 3]!, data[at + 4]!, data[at + 5]!)
      context.drawImage(stamp, -stamp.width / 2, -stamp.height / 2)
      context.setTransform(1, 0, 0, 1, 0, 0)
    }
  }

  private cellOf(data: Float32Array, at: number): Cell | undefined {
    const size = Math.round(data[at + 4]! * SIZES)
    // Gespiegelt oder gestaucht sind nur Rotoren.
    if (data[at + 4] !== data[at + 5] || size < 1 || size >= MOST_SIZES) return undefined
    const step = ((Math.round((data[at + 3]! * STEPS) / 360) % STEPS) + STEPS) % STEPS
    const key = (data[at]! * STEPS + step) * MOST_SIZES + size
    const known = this.cells.get(key)
    if (known) return known
    const stamp = this.stamps.get(data[at]!)
    if (!stamp) return undefined
    const factor = size / SIZES
    const side = Math.ceil((factor * (step ? Math.hypot(stamp.width, stamp.height) : Math.max(stamp.width, stamp.height)) + 1) / 8) * 8
    const page = side > LARGEST ? undefined : this.pageFor(side)
    if (!page) return undefined
    const across = Math.floor(PAGE / side)
    const cell = { page, x: (page.used % across) * side, y: Math.floor(page.used / across) * side }
    page.used++
    turn(page.context, cell.x + side / 2, cell.y + side / 2, (step * 360) / STEPS, factor, factor)
    page.context.drawImage(stamp, -stamp.width / 2, -stamp.height / 2)
    this.cells.set(key, cell)
    return cell
  }

  /** Auf einer Seite liegen nur gleich große Bilder, so bleibt kein Platz ungenutzt und nichts muss gesucht werden. */
  private pageFor(side: number): Page | undefined {
    const fits = Math.floor(PAGE / side) ** 2
    for (let i = this.pages.length; i--;) {
      const page = this.pages[i]!
      if (page.side === side && page.used < fits) return page
    }
    if (this.pages.length >= MOST_PAGES) {
      // Was davon noch gebraucht wird, entsteht mit dem nächsten Bild neu.
      if (this.now() - this.renewed < RENEW_MS) return undefined
      this.renewed = this.now()
      this.cells = new Map()
      this.pages = []
      this.found.fill(undefined)
    }
    const canvas = this.make(PAGE, PAGE)
    const context = canvas.getContext('2d') as Context | null
    if (!context) return undefined
    context.imageSmoothingQuality = 'high'
    this.guard(canvas)
    const page = { canvas, context, side, used: 0 }
    this.pages.push(page)
    return page
  }
}

function turn(context: Context, x: number, y: number, degrees: number, width: number, height: number) {
  const angle = (degrees * Math.PI) / 180
  const [sin, cos] = degrees ? [Math.sin(angle), Math.cos(angle)] : [0, 1]
  context.setTransform(cos * width, sin * width, -sin * height, cos * height, x, y)
}

export type Numbers = Float32Array<ArrayBuffer>
/** Nachrichten an den Maler. `layer`: welche Fläche der Karte, `counts`: Zeichen je Kachel. */
export type ToPainter =
  | { put: number; stamp: ImageBitmap }
  | { drop: number }
  | { layer: number; side: number; data: Numbers; counts: number[] }
/** Die fertigen Kacheln. `data` kommt zurück und wird wieder benutzt. */
export interface FromPainter { layer: number; pictures: ImageBitmap[]; data: Numbers }
