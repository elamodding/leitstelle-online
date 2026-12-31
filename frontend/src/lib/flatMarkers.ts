import L from 'leaflet'

/** Was Leaflet nur intern anbietet. */
interface Inner extends L.Marker {
  _icon?: HTMLElement
  _setPos(pos: L.Point): void
}
/** Diese Zeichen bewegen sich ständig. Auf einer eigenen Ebene verschiebt sie die Grafikkarte, ohne sie neu zu zeichnen. */
const MOVING = /\bmarker-(vehicle|responder|transfer)\b/

/**
 * Leaflet gibt jedem Zeichen eine eigene Ebene auf der Grafikkarte. Bei Dutzenden Wachen und Einsätzen muss sie in jedem Bild
 * alle übereinanderlegen, auch wenn sich keines davon bewegt. Ruhende Zeichen teilen sich hier eine Ebene.
 */
export const isMoving = (className: string) => MOVING.test(className)
const setPos = (L.Marker.prototype as Inner)._setPos
L.Marker.include({
  _setPos(this: Inner, pos: L.Point) {
    setPos.call(this, pos)
    const icon = this._icon
    if (icon && !isMoving(icon.className)) icon.style.transform = `translate(${pos.x}px, ${pos.y}px)`
  },
})
