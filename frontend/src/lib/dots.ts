import type L from 'leaflet'

/** Ein Fahrzeug als Punkt auf der Karte. */
export interface Dot { /** Fehlt bei allem, was sich nicht anklicken lässt. */ id?: number; lat: number; lon: number; color: string; blue: boolean; own: boolean }

/** Erst deutlich unter der Grenze gibt es wieder einzelne Bilder, sonst spränge die Darstellung hin und her. */
export const isCrowded = (count: number, limit: number, before: boolean) => count > (before ? limit * 0.8 : limit)

/** Der nächste Punkt höchstens `reach` Bildpunkte entfernt. */
export function nearestDot(spots: { id: number; x: number; y: number }[], x: number, y: number, reach: number): number | undefined {
  let best: number | undefined
  let distance = reach
  for (const spot of spots) {
    const d = Math.hypot(spot.x - x, spot.y - y)
    if (d <= distance) [best, distance] = [spot.id, d]
  }
  return best
}

const PANE = 'dots'
const SIZE = 4.5
const FOREIGN = 3.5
/** So viel ragt die Fläche an jeder Seite über das Bild. Beim Verschieben sind die Punkte dort schon da. */
const MARGIN = 0.12
/** Zeichnet beliebig viele Fahrzeuge auf eine einzige Fläche. Hunderte einzelner Bilder schafft ein schwaches Gerät nicht. */
export function dotLayer(map: L.Map) {
  const pane = map.createPane(PANE)
  pane.style.zIndex = '590'
  pane.style.pointerEvents = 'none'
  const canvas = document.createElement('canvas')
  canvas.className = 'vehicle-dots'
  canvas.setAttribute('aria-hidden', 'true')
  pane.append(canvas)
  let spots: { id: number; x: number; y: number }[] = []
  let drawn = false
  // Auch leer legte der Browser sie sonst in jedem Bild über die Karte.
  canvas.style.display = 'none'
  // Beim Zoomen verschiebt Leaflet alles, bis das nächste Bild kommt.
  const hide = () => (canvas.style.visibility = 'hidden')
  map.on('zoomstart', hide)

  function clear() {
    if (!drawn) return
    drawn = false
    spots = []
    canvas.width = canvas.height = 0
    canvas.style.display = 'none'
  }
  return {
    clear,
    /** @param sharp feiner Bildschirm voll ausnutzen, @param lit blinkendes Blaulicht gerade an */
    draw(dots: Dot[], sharp: boolean, lit: boolean) {
      const size = map.getSize()
      const left = Math.round(size.x * MARGIN)
      const top = Math.round(size.y * MARGIN)
      const width = size.x + 2 * left
      const height = size.y + 2 * top
      const ratio = sharp ? Math.min(2, window.devicePixelRatio || 1) : 1
      if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
        canvas.width = Math.round(width * ratio)
        canvas.height = Math.round(height * ratio)
        canvas.style.width = `${width}px`
        canvas.style.height = `${height}px`
      }
      const origin = map.containerPointToLayerPoint([-left, -top])
      canvas.style.transform = `translate(${origin.x}px, ${origin.y}px)`
      canvas.style.visibility = ''
      canvas.style.display = ''
      const context = canvas.getContext('2d')
      if (!context) return
      drawn = true
      context.setTransform(ratio, 0, 0, ratio, 0, 0)
      context.clearRect(0, 0, width, height)
      spots = []
      for (const dot of dots) {
        const point = map.latLngToLayerPoint([dot.lat, dot.lon])
        const x = point.x - origin.x
        const y = point.y - origin.y
        if (x < -9 || y < -9 || x > width + 9 || y > height + 9) continue
        if (dot.id !== undefined) spots.push({ id: dot.id, x: point.x, y: point.y })
        context.beginPath()
        context.arc(x, y, dot.own ? SIZE : FOREIGN, 0, 2 * Math.PI)
        context.fillStyle = dot.color
        context.fill()
        // Blaulicht als blauer Rand.
        context.lineWidth = dot.blue && lit ? 2.5 : 1.2
        context.strokeStyle = dot.blue && lit ? '#2f8fff' : '#fff'
        context.stroke()
      }
      // Steht alles auf den Wachen, ist die Fläche leer und bleibt aus dem Bild.
      if (!dots.length) canvas.style.display = 'none'
    },
    /** Das Fahrzeug an dieser Stelle des Kartenausschnitts. */
    at: (point: L.Point, reach: number) => {
      const { x, y } = map.containerPointToLayerPoint(point)
      return nearestDot(spots, x, y, reach)
    },
  }
}
