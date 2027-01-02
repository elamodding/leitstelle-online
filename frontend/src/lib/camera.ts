import type L from 'leaflet'

/** Was gerade zu sehen ist: Zoomstufe und der Weltpunkt dieser Stufe, der auf dem Ursprung der Kartenebene liegt. */
export interface Camera { zoom: number; x: number; y: number }

/** Weltpunkt bei Zoom 0, wie Leaflet ihn rechnet. Jede Stufe verdoppelt ihn. */
export const worldX = (lon: number) => (lon / 360 + 0.5) * 256
export function worldY(lat: number): number {
  const sin = Math.sin((Math.min(85.0511287798, Math.max(-85.0511287798, lat)) * Math.PI) / 180)
  return (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * 256
}

/** Nach einem Druck auf Plus oder Minus gleitet Leaflet so lange zur neuen Stufe, siehe `.leaflet-zoom-anim` in `leaflet.css`. */
const GLIDE_MS = 250
/** Die Kurve dazu: `cubic-bezier(0, 0, 0.25, 1)`. */
export function glideShare(passed: number): number {
  const x = Math.min(1, Math.max(0, passed / GLIDE_MS))
  let low = 0
  let high = 1
  for (let i = 0; i < 20; i++) {
    const t = (low + high) / 2
    if (0.75 * (1 - t) * t * t + t * t * t < x) low = t
    else high = t
  }
  const t = (low + high) / 2
  return 3 * (1 - t) * t * t + t * t * t
}

/** Zwischenstand des Gleitens: Der Browser vergrößert die Kacheln gleichmäßig und verschiebt sie gleichmäßig, also rechnet das hier auch so. */
export function between(from: Camera, to: Camera, share: number): Camera {
  return {
    zoom: from.zoom + Math.log2(1 + (2 ** (to.zoom - from.zoom) - 1) * share),
    x: from.x + (to.x - from.x) * share,
    y: from.y + (to.y - from.y) * share,
  }
}

interface Inner extends L.Map {
  _animatingZoom?: boolean
  /** Unsichtbares Element, das genauso gleitet wie die Kacheln. */
  _proxy?: HTMLElement
  _getNewPixelOrigin(center: L.LatLng, zoom: number): L.Point
}

/**
 * Blick der Karte für alles, was sie nicht selbst bewegt. Leaflet meldet beim Gleiten sofort die neue Stufe, obwohl die Kacheln erst
 * auf dem Weg dorthin sind. Zeichen auf einer eigenen Fläche ständen dann neben der Straße.
 */
export function cameraOf(map: L.Map): () => Camera {
  const inner = map as Inner
  let glide: { from: Camera; to: Camera; start: number } | undefined
  const now = () => {
    const { x, y } = map.getPixelOrigin()
    return { zoom: map.getZoom(), x, y }
  }
  map.on('zoomanim', (e) => {
    const { x, y } = inner._getNewPixelOrigin(e.center, e.zoom)
    glide = { from: now(), to: { zoom: e.zoom, x, y }, start: performance.now() }
  })
  /** Der Browser beginnt erst mit seinem nächsten Bild, und ohne Animationen gleitet gar nichts. Deshalb zählt seine Uhr. */
  function passed(start: number): number {
    if (!inner._proxy?.getAnimations) return performance.now() - start
    const running = inner._proxy.getAnimations()[0]
    return running ? Number(running.currentTime ?? 0) : GLIDE_MS
  }
  return () => (glide && inner._animatingZoom ? between(glide.from, glide.to, glideShare(passed(glide.start))) : now())
}
