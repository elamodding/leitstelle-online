import { describe, expect, it } from 'vitest'
import { containerOf, LOADED, loadingAt } from '@/lib/container'
import type { EquipmentType, Vehicle } from '@/lib/types'

describe('Abrollbehälter auf der Karte', () => {
  it('steht fest am Boden, bis der Haken greift', () => {
    const onGround = [0, 0.1, 0.2, 0.34, 0.5].map((p) => loadingAt(p)).map((l) => l.truck + l.box)
    onGround.forEach((place) => expect(place).toBeCloseTo(onGround[0]!))
    expect(loadingAt(0).truck).toBeLessThan(0)
    expect(loadingAt(0.2).reversing).toBe(true)
  })

  it('wird aufgezogen und liegt zur Abfahrt auf dem Fahrzeug', () => {
    expect(loadingAt(0.5).arm).toBeCloseTo(1)
    expect(loadingAt(0.7).box).toBeLessThan(loadingAt(0.55).box)
    const end = loadingAt(0.95)
    expect(end.box).toBeCloseTo(0)
    expect(end.arm).toBeCloseTo(0)
    expect(loadingAt(1)).toBe(LOADED)
  })

  it('erkennt den Behälter eines Fahrzeugs', () => {
    const types = new Map([[1, { kind: 'MODULE' }], [2, { kind: 'CONTAINER', key: 'ab-tank' }]]) as unknown as Map<number, EquipmentType>
    expect(containerOf({ equipment: [1] } as Vehicle, types)).toBeUndefined()
    expect(containerOf({ equipment: [2, 1] } as Vehicle, types)?.key).toBe('ab-tank')
  })
})
