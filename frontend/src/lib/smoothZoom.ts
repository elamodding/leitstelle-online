import L from 'leaflet'
import { glide, wheelSteps } from './zoomSteps'

/** Was Leaflet nur intern anbietet. */
interface Inner extends L.Map {
  _animatingZoom?: boolean
  _onZoomTransitionEnd(): void
  _stop(): void
  _rawPanBy(offset: L.Point): void
  _limitZoom(zoom: number): number
  _limitCenter(center: L.LatLng, zoom: number, bounds?: L.LatLngBoundsExpression): L.LatLng
  _moveStart(zoomChanged: boolean, noMoveStart: boolean): void
  _move(center: L.LatLng, zoom: number, data?: object): void
  _moveEnd(zoomChanged: boolean): void
}
interface Wheel extends L.Handler {
  _map: Inner
  _frame?: number
  _goal: number
  _at: L.Point
  _held: L.LatLng
  _set: { center: L.LatLng; zoom: number }
  _onWheelScroll(e: WheelEvent): void
  _glide(last: number, time: number): void
  _finish(): void
}

/**
 * Stufenloses Zoomen für jede Karte: Das Mausrad zoomt fließend auf den Mauszeiger zu und bleibt stehen, wo man aufhört.
 * Leaflet spränge sonst von einer ganzen Stufe zur nächsten.
 */
L.Map.mergeOptions({ zoomSnap: 0 })
const handler = (L.Map as unknown as { ScrollWheelZoom: typeof L.Handler & { include(methods: object): void } }).ScrollWheelZoom
const stopWheel = (handler.prototype as L.Handler).removeHooks!
handler.include({
  removeHooks(this: Wheel) {
    stopWheel.call(this)
    if (this._frame) this._finish()
  },

  _onWheelScroll(this: Wheel, e: WheelEvent) {
    L.DomEvent.stop(e)
    const map = this._map
    if (!this._frame) {
      map._stop()
      // Gruppen von Einsätzen blenden nach dem letzten Zoomen noch über, ihre Zeichen hinkten sonst hinterher.
      map.getPane('mapPane')?.classList.remove('leaflet-cluster-anim')
      // Zoomt die Karte noch nach einem Knopfdruck, geht es von dort weiter.
      if (map._animatingZoom) map._onZoomTransitionEnd()
      this._goal = map.getZoom()
    }
    this._goal = map._limitZoom(this._goal + wheelSteps(L.DomEvent.getWheelDelta(e), e.ctrlKey && !e.deltaMode ? e.deltaY : undefined))
    this._at = map.mouseEventToContainerPoint(e)
    this._held = map.containerPointToLatLng(this._at)
    if (this._frame || this._goal === map.getZoom()) return
    this._set = { center: map.getCenter(), zoom: map.getZoom() }
    map._moveStart(true, false)
    const start = performance.now()
    this._frame = requestAnimationFrame((time) => this._glide(start, time))
  },

  _glide(this: Wheel, last: number, time: number) {
    const map = this._map
    const toCenter = map.options.scrollWheelZoom === 'center'
    // Inzwischen hat jemand die Karte verschoben oder ist woanders hingesprungen. Dann gilt das.
    if (map._animatingZoom || map.getZoom() !== this._set.zoom || (!toCenter && !map.getCenter().equals(this._set.center, 1e-9))) return this._finish()
    const zoom = glide(map.getZoom(), this._goal, Math.min(100, Math.max(0, time - last)))
    const center = toCenter ? map.getCenter()
      : map.unproject(map.project(this._held, zoom).subtract(this._at.subtract(map.getSize().divideBy(2))), zoom)
    // Wie bei zwei Fingern: Die Kacheln wachsen mit, neue lädt die Karte erst bei einer anderen Stufe.
    map._move(map._limitCenter(center, zoom, map.options.maxBounds), zoom, { pinch: true })
    this._set = { center: map.getCenter(), zoom: map.getZoom() }
    if (zoom === this._goal) this._finish()
    else this._frame = requestAnimationFrame((next) => this._glide(time, next))
  },

  _finish(this: Wheel) {
    cancelAnimationFrame(this._frame!)
    this._frame = undefined
    this._map._moveEnd(true)
  },
})

/**
 * Rückt die Karte beim Mitfahren ohne Übergang nach. Mitten im Zoomen gilt die Bewegung noch nicht als beendet: Linien und
 * Einsatzgruppen rechneten sonst mit der neuen Stufe, bevor sie davon erfahren haben.
 */
export function nudge(map: L.Map, offset: L.Point) {
  const wheel = map.scrollWheelZoom as Wheel
  const fingers = map.touchZoom as L.Handler & { _zooming?: boolean }
  if (wheel._frame || fingers?._zooming) {
    (map as Inner)._rawPanBy(offset)
    map.fire('move')
  } else map.panBy(offset, { animate: false })
}
