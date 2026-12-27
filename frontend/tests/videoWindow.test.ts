import { describe, expect, it } from 'vitest'
import { fit, MIN_WIDTH, RATIO, readPlace } from '@/lib/videoWindow'

describe('Video-Fenster', () => {
  it('fängt mit dem üblichen Platz an, wenn nichts oder Unsinn gespeichert ist', () => {
    const start = readPlace(null)
    expect(start).toMatchObject({ open: false, muted: true })
    expect(readPlace('kaputt')).toEqual(start)
    expect(readPlace('null')).toEqual(start)
    expect(readPlace('{"x":"5","width":null,"open":1}')).toEqual(start)
    expect(readPlace('{"x":7,"open":true,"muted":false}')).toEqual({ ...start, x: 7, open: true, muted: false })
  })

  it('bleibt ganz auf dem Bildschirm und behält das Hochformat', () => {
    const place = { open: true, x: 5000, y: -30, width: 5000, muted: true }
    const { x, y, width } = fit(place, { width: 1200, height: 800 })
    expect(width * RATIO).toBeLessThanOrEqual(800)
    expect(x + width).toBe(1200)
    expect(y).toBe(0)
    expect(fit({ ...place, width: 1 }, { width: 1200, height: 800 }).width).toBe(MIN_WIDTH)
    expect(fit({ ...place, x: 40, y: 50, width: 300 }, { width: 1200, height: 800 })).toMatchObject({ x: 40, y: 50, width: 300 })
  })
})
