import type { ImageKind } from './types'

/** Bilder für Grafikpacks und für Verbünde. */
export type PictureKind = ImageKind | 'ALLIANCE_LOGO' | 'ALLIANCE_BANNER'

/** Größe, auf die der Server höchstens verkleinert. Mehr zu schicken bringt nichts. */
export const TARGET: Record<PictureKind, { width: number; height: number }> = {
  VEHICLE: { width: 640, height: 640 },
  ICON: { width: 128, height: 128 },
  BANNER: { width: 1200, height: 480 },
  ALLIANCE_LOGO: { width: 256, height: 256 },
  ALLIANCE_BANNER: { width: 1200, height: 400 },
}
/** Größer wird während der Bearbeitung nicht gerechnet, sonst stockt es am Handy. */
const WORK = 1400

export interface Point {
  x: number
  y: number
}

export function canvasOf(width: number, height: number): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(width))
  canvas.height = Math.max(1, Math.round(height))
  const context = canvas.getContext('2d', { willReadFrequently: true })!
  context.imageSmoothingQuality = 'high'
  return [canvas, context]
}

export function scaled(source: CanvasImageSource, width: number, height: number, limit: { width: number; height: number }) {
  const scale = Math.min(1, limit.width / width, limit.height / height)
  const [canvas, context] = canvasOf(width * scale, height * scale)
  context.drawImage(source, 0, 0, canvas.width, canvas.height)
  return canvas
}

/** Liest eine Datei, ohne sie als Adresse einzubinden, denn das verbietet die Seite. */
export async function readImage(file: Blob): Promise<HTMLCanvasElement> {
  const bitmap = await createImageBitmap(file)
  const canvas = scaled(bitmap, bitmap.width, bitmap.height, { width: WORK, height: WORK })
  bitmap.close()
  return canvas
}

export function rotate(source: HTMLCanvasElement, degrees: number): HTMLCanvasElement {
  const angle = (degrees * Math.PI) / 180
  const [sin, cos] = [Math.abs(Math.sin(angle)), Math.abs(Math.cos(angle))]
  const [canvas, context] = canvasOf(source.width * cos + source.height * sin, source.width * sin + source.height * cos)
  context.translate(canvas.width / 2, canvas.height / 2)
  context.rotate(angle)
  context.drawImage(source, -source.width / 2, -source.height / 2)
  return canvas
}

export function mirror(source: HTMLCanvasElement): HTMLCanvasElement {
  const [canvas, context] = canvasOf(source.width, source.height)
  context.scale(-1, 1)
  context.drawImage(source, -source.width, 0)
  return canvas
}

export function crop(source: HTMLCanvasElement, a: Point, b: Point): HTMLCanvasElement {
  const x = Math.max(0, Math.min(a.x, b.x))
  const y = Math.max(0, Math.min(a.y, b.y))
  const [canvas, context] = canvasOf(Math.min(source.width, Math.max(a.x, b.x)) - x, Math.min(source.height, Math.max(a.y, b.y)) - y)
  context.drawImage(source, -x, -y)
  return canvas
}

/** Behält nur, was innerhalb des gezeichneten Umrisses liegt. */
export function cutOut(source: HTMLCanvasElement, outline: Point[]): HTMLCanvasElement {
  const [canvas, context] = canvasOf(source.width, source.height)
  context.beginPath()
  outline.forEach((p) => context.lineTo(p.x, p.y))
  context.closePath()
  context.fill()
  context.globalCompositeOperation = 'source-in'
  context.drawImage(source, 0, 0)
  return canvas
}

/**
 * Macht die zusammenhängende Fläche um einen Punkt durchsichtig, solange ihre Farbe der angeklickten ähnelt.
 *
 * @param data      Bildpunkte, je vier Werte, werden verändert
 * @param tolerance 0 bis 100
 */
export function erase(data: Uint8ClampedArray, width: number, height: number, x: number, y: number, tolerance: number) {
  const start = y * width + x
  const color = [0, 1, 2].map((c) => data[start * 4 + c]!)
  const limit = (tolerance * 4.42) ** 2
  const seen = new Uint8Array(width * height)
  const queue = [start]
  seen[start] = 1
  while (queue.length) {
    const at = queue.pop()!
    const i = at * 4
    // Schon Durchsichtiges verbindet Flächen, damit ein zweiter Klick nicht an der ersten endet.
    const distance = data[i + 3] === 0 ? 0 : color.reduce((sum, c, n) => sum + (data[i + n]! - c) ** 2, 0)
    if (distance > limit) continue
    data[i + 3] = 0
    const column = at % width
    for (const next of [column > 0 ? at - 1 : -1, column < width - 1 ? at + 1 : -1, at - width, at + width]) {
      if (next < 0 || next >= seen.length || seen[next]) continue
      seen[next] = 1
      queue.push(next)
    }
  }
}

/** Kleinstes Rechteck um alles Sichtbare, leer bei einem ganz durchsichtigen Bild. */
export function boundsOf(data: Uint8ClampedArray, width: number, height: number): [Point, Point] | undefined {
  let [left, top, right, bottom] = [width, height, 0, 0]
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      if (data[(y * width + x) * 4 + 3]! <= 8) continue
      left = Math.min(left, x)
      right = Math.max(right, x + 1)
      top = Math.min(top, y)
      bottom = Math.max(bottom, y + 1)
    }
  }
  return right ? [{ x: left, y: top }, { x: right, y: bottom }] : undefined
}

export const pixelsOf = (canvas: HTMLCanvasElement) => canvas.getContext('2d')!.getImageData(0, 0, canvas.width, canvas.height)

/** Logos der Verbünde bekommen Rand, bis sie quadratisch sind, ihre Banner werden mittig auf 3:1 beschnitten. */
export function shape(source: HTMLCanvasElement, kind: PictureKind): HTMLCanvasElement {
  const { width, height } = source
  if (kind !== 'ALLIANCE_LOGO' && kind !== 'ALLIANCE_BANNER') return source
  const side = Math.max(width, height)
  const [w, h] = kind === 'ALLIANCE_LOGO' ? [side, side] : [Math.min(width, height * 3), Math.min(height, width / 3)]
  const [canvas, context] = canvasOf(w, h)
  context.drawImage(source, (canvas.width - width) / 2, (canvas.height - height) / 2)
  return canvas
}

/** Schneidet durchsichtige Ränder ab, verkleinert und verpackt das Bild für den Server. Leer, wenn nichts zu sehen ist. */
export async function finish(source: HTMLCanvasElement, kind: PictureKind): Promise<File | undefined> {
  const bounds = boundsOf(pixelsOf(source).data, source.width, source.height)
  if (!bounds) return undefined
  const trimmed = shape(crop(source, ...bounds), kind)
  const result = scaled(trimmed, trimmed.width, trimmed.height, TARGET[kind])
  const blob = await new Promise<Blob | null>((resolve) => result.toBlob(resolve, 'image/png'))
  return blob ? new File([blob], 'bild.png', { type: 'image/png' }) : undefined
}
