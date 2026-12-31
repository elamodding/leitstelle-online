import L from 'leaflet'
import { isBlank } from './blank'

/** Was Leaflet nur intern anbietet. */
interface Path extends L.Path {
  _parts?: L.Point[][]
  _pxBounds?: L.Bounds
  _empty?(): boolean
}
interface Order { layer: Path; next: Order | null }
interface Surface extends L.Canvas {
  _bounds?: L.Bounds
  _container?: HTMLElement
  _drawFirst?: Order
  _draw(): void
}
interface Grid {
  _getTilePos(coords: L.Coords): L.Point
  _tileCoordsToKey(coords: L.Coords): string
  _tiles: Record<string, { el: HTMLElement } | undefined>
  _addTile(coords: L.Coords, container: HTMLElement): void
}

function isVisible(path: Path, bounds: L.Bounds) {
  if (!path._pxBounds?.isValid() || !path._pxBounds.intersects(bounds)) return false
  const { _parts: parts } = path
  if (!parts) return !path._empty?.()
  return !!parts.length && !(path instanceof L.Polygon && isBlank(parts, bounds.min!, bounds.max!))
}

/**
 * Jede Zeichenfläche ist größer als die ganze Karte. Auch leer legt der Browser sie bei jeder Bewegung in jedem Bild über alles
 * andere. Ist nichts darauf zu sehen, nimmt er sie hier aus dem Bild.
 */
const draw = (L.Canvas.prototype as unknown as Surface)._draw
L.Canvas.include({
  _draw(this: Surface) {
    draw.call(this)
    const { _bounds: bounds, _container: container } = this
    if (!bounds || !container) return
    let order = this._drawFirst ?? null
    while (order && !isVisible(order.layer, bounds)) order = order.next
    container.style.display = order ? '' : 'none'
  },
})

/** Leaflet gibt jeder Kachel eine eigene Ebene auf der Grafikkarte, am großen Bildschirm sind das über 60. Hier teilen sie sich eine. */
const addTile = (L.GridLayer.prototype as unknown as Grid)._addTile
L.GridLayer.include({
  _addTile(this: Grid, coords: L.Coords, container: HTMLElement) {
    addTile.call(this, coords, container)
    const tile = this._tiles[this._tileCoordsToKey(coords)]?.el
    const { x, y } = this._getTilePos(coords)
    if (tile) tile.style.transform = `translate(${x}px, ${y}px)`
  },
})
