import { describe, expect, it } from 'vitest'
import { pull, trailerOf, type Tow } from '@/lib/trailer'
import type { EquipmentType, Vehicle } from '@/lib/types'

/** Fährt in Schritten von zwei Punkten. */
function drive(tow: Tow | undefined, at: { x: number; y: number }, heading: number, steps: number) {
  for (let i = 0; i < steps; i++) {
    at.x += Math.sin((heading * Math.PI) / 180) * 2
    at.y -= Math.cos((heading * Math.PI) / 180) * 2
    tow = pull(tow, at, heading, 16, 11, 1)
  }
  return tow!
}

describe('Anhänger auf der Karte', () => {
  it('läuft gerade hinterher und schert in der Kurve später ein', () => {
    const at = { x: 0, y: 0 }
    let tow = drive(undefined, at, 0, 20)
    expect(tow.heading).toBeCloseTo(0)
    tow = drive(tow, at, 90, 3)
    expect(tow.heading).toBeGreaterThan(5)
    expect(tow.heading).toBeLessThan(80)
    tow = drive(tow, at, 90, 60)
    expect(tow.heading).toBeCloseTo(90, 0)
  })

  it('knickt beim Wenden nicht ins Zugfahrzeug ein', () => {
    const at = { x: 0, y: 0 }
    const tow = drive(drive(undefined, at, 0, 10), at, 180, 1)
    expect(Math.abs(tow.heading - 180)).toBeLessThanOrEqual(75)
  })

  it('behält beim Zoomen seine Richtung', () => {
    const before: Tow = { heading: 40, x: 5, y: 5, zoom: 15 }
    expect(pull(before, { x: 900, y: 900 }, 0, 16, 11, 1).heading).toBe(40)
  })

  it('erkennt nur Anhänger als Gespann', () => {
    const types = new Map([[1, { kind: 'MODULE' }], [2, { kind: 'TRAILER', key: 'anh-mzb' }]]) as unknown as Map<number, EquipmentType>
    expect(trailerOf({ equipment: [1] } as Vehicle, types)).toBeUndefined()
    expect(trailerOf({ equipment: [1, 2] } as Vehicle, types)?.key).toBe('anh-mzb')
  })
})
