import { describe, expect, it } from 'vitest'
import { refittable, refittedType, refitValue } from '../src/lib/refit'
import type { VehicleType } from '../src/lib/types'

const type = { org: 'fire', speedFactor: 1, capabilities: { roles: ['LF'], water: 2000, pump: 1500 } } as unknown as VehicleType
const limits = { refitTank: 15, refitPump: 10, refitLoad: 20, refitSpeed: 5 }

describe('Umrüsten', () => {
  it('lässt das Fahrzeug ohne Umrüstungen, wie es ist', () => {
    expect(refittedType(type, {}, limits)).toBe(type)
    expect(refittedType(type, { refits: {} }, limits)).toBe(type)
  })
  it('verbessert nur, was das Fahrzeug hat', () => {
    const fitted = refittedType(type, { refits: { TANK: 2, LOAD: 3, SPEED: 1 } }, limits)!
    expect(fitted.capabilities.water).toBe(2600)
    expect(fitted.capabilities.pump).toBe(1500)
    expect(fitted.capabilities.load).toBeUndefined()
    expect(fitted.speedFactor).toBeCloseTo(1.05)
  })
  it('kennt nur Fahrzeuge der Feuerwehr auf Rädern', () => {
    expect(refittable(type)).toBe(true)
    expect(refittable({ ...type, org: 'ems' })).toBe(false)
    expect(refittable({ ...type, capabilities: { ...type.capabilities, air: true } })).toBe(false)
    expect(refitValue('TANK', 2300)).toBe('2.300 Liter')
  })
})
