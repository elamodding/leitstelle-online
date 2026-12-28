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
  // Beim Zoomen verschiebt Leaflet alles, bis das nächste Bild kommt.
  const hide = () => (canvas.style.visibility = 'hidden')
  map.on('zoomstart', hide)

  function clear() {
    if (!drawn) return
    drawn = false
    spots = []
    canvas.width = canvas.height = 0
  }
  return {
    clear,
    /** @param sharp feiner Bildschirm voll ausnutzen, @param lit blinkendes Blaulicht gerade an */
    draw(dots: Dot[], sharp: boolean, lit: boolean) {
      const { x: width, y: height } = map.getSize()
      const ratio = sharp ? Math.min(2, window.devicePixelRatio || 1) : 1
      if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
        canvas.width = Math.round(width * ratio)
        canvas.height = Math.round(height * ratio)
        canvas.style.width = `${width}px`
        canvas.style.height = `${height}px`
      }
      const origin = map.containerPointToLayerPoint([0, 0])
      canvas.style.transform = `translate(${origin.x}px, ${origin.y}px)`
      canvas.style.visibility = ''
      const context = canvas.getContext('2d')
      if (!context) return
      drawn = true
      context.setTransform(ratio, 0, 0, ratio, 0, 0)
      context.clearRect(0, 0, width, height)
      spots = []
      for (const dot of dots) {
        const { x, y } = map.latLngToContainerPoint([dot.lat, dot.lon])
        if (x < -9 || y < -9 || x > width + 9 || y > height + 9) continue
        if (dot.id !== undefined) spots.push({ id: dot.id, x, y })
        context.beginPath()
        context.arc(x, y, dot.own ? SIZE : FOREIGN, 0, 2 * Math.PI)
        context.fillStyle = dot.color
        context.fill()
        // Blaulicht als blauer Rand.
        context.lineWidth = dot.blue && lit ? 2.5 : 1.2
        context.strokeStyle = dot.blue && lit ? '#2f8fff' : '#fff'
        context.stroke()
      }
    },
    /** Das Fahrzeug an dieser Stelle des Kartenausschnitts. */
    at: (point: { x: number; y: number }, reach: number) => nearestDot(spots, point.x, point.y, reach),
  }
}
