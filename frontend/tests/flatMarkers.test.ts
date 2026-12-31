import { expect, it, vi } from 'vitest'

class Marker {
  _icon = { className: '', style: { transform: '' } }
  static include(methods: object) { Object.assign(Marker.prototype, methods) }
  _setPos({ x, y }: { x: number; y: number }) { this._icon.style.transform = `translate3d(${x}px, ${y}px, 0px)` }
}
vi.mock('leaflet', () => ({ default: { Marker } }))
await import('@/lib/flatMarkers')

it('gibt nur bewegten Zeichen eine eigene Ebene auf der Grafikkarte', () => {
  const at = (className: string) => {
    const marker = new Marker()
    marker._icon.className = `leaflet-marker-icon ${className}`
    marker._setPos({ x: 12, y: 34 })
    return marker._icon.style.transform
  }
  expect(at('marker')).toBe('translate(12px, 34px)')
  expect(at('marker-vehicle')).toBe('translate3d(12px, 34px, 0px)')
  expect(at('marker-responder marker-transfer')).toBe('translate3d(12px, 34px, 0px)')
})
