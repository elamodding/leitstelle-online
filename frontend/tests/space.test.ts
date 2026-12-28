import { describe, expect, it } from 'vitest'
import { circlePoints, isAhead, relative } from '@/lib/space'

describe('3D-Karte', () => {
  it('zeichnet einen geschlossenen Kreis in Metern', () => {
    const points = circlePoints(51, 13, 1000, 4)
    expect(points).toHaveLength(5)
    expect(points[4]).toEqual(points[0])
    expect((points[0]![1] - 51) * 111_195).toBeCloseTo(1000, 0)
    // Nach Osten sind es wegen der Breite mehr Grad als nach Norden.
    expect((points[1]![0] - 13) * 111_195 * Math.cos((51 * Math.PI) / 180)).toBeCloseTo(1000, 0)
  })
  it('sortiert aus, was hinter der Kamera liegt', () => {
    const north = { lat: 51, lon: 13, bearing: 0, behind: 500 }
    expect(isAhead(north, 51.1, 13)).toBe(true)
    expect(isAhead(north, 50.997, 13)).toBe(true)
    expect(isAhead(north, 50.9, 13)).toBe(false)
    expect(isAhead({ ...north, bearing: 180 }, 50.9, 13)).toBe(true)
  })
  it('dreht Himmelsrichtungen mit der Karte', () => {
    expect(relative(10, 90)).toBe(280)
    expect(relative(90, -90)).toBe(180)
  })
})
