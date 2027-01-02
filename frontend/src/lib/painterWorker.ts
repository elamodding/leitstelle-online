import { Painter, type FromPainter, type ToPainter } from './painter'

/** Eigener Thread für die Zeichen auf der Karte. So bleibt die Seite auch bei Hunderten fahrenden Fahrzeugen frei für die Bedienung. */
const painter = new Painter((width, height) => new OffscreenCanvas(width, height))
const tile = new OffscreenCanvas(1, 1)
const context = tile.getContext('2d')!
painter.guard(tile)

self.onmessage = ({ data: message }: MessageEvent<ToPainter>) => {
  if ('put' in message) return painter.put(message.put, message.stamp)
  if ('drop' in message) return painter.drop(message.drop)
  // Die Seite beginnt danach mit einem neuen Thread und neuen Bildern.
  if (painter.lost) throw new Error('Die Grafikkarte hat ihren Speicher verloren')
  const { layer, side, data, counts } = message
  if (tile.width !== side) tile.width = tile.height = side
  painter.prepare(data, counts.reduce((a, b) => a + b, 0))
  let from = 0
  // Nach jeder Kachel ist die Fläche wieder leer und bereit für die nächste.
  const pictures = counts.map((count) => {
    painter.paint(context, data, from, (from += count))
    return tile.transferToImageBitmap()
  })
  const answer: FromPainter = { layer, pictures, data }
  ;(self as unknown as Worker).postMessage(answer, [...pictures, data.buffer])
}
