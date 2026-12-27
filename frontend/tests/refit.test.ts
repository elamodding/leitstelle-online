import { describe, expect, it } from 'vitest'
import { refitCost, refitOffer, refittable, refittedType, refitText, refitValue } from '../src/lib/refit'
import type { VehicleType } from '../src/lib/types'

const type = { org: 'fire', speedFactor: 1, capabilities: { roles: ['LF'], water: 2000, pump: 1500 } } as unknown as VehicleType

describe('Umrüsten', () => {
  it('lässt das Fahrzeug ohne Umrüstungen, wie es ist', () => {
    expect(refittedType(type, {})).toBe(type)
    expect(refittedType(type, { refits: {} })).toBe(type)
  })
  it('verbessert nur, was das Fahrzeug hat', () => {
    const fitted = refittedType(type, { refits: { TANK: 30, LOAD: 60, SPEED: 5 } })!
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
  it('wird mit jedem Prozent teurer', () => {
    expect(refitCost(10_000, 8, 0, 10)).toBe(800)
    expect(refitCost(10_000, 8, 10, 20)).toBe(2400)
    expect(refitCost(10_000, 8, 0, 20)).toBe(3200)
  })
  it('rechnet Preis und Zeit für alles zusammen', () => {
    const overview = { price: 10_000, minutesPer10: 30, minMinutes: 15, maxMinutes: 100, options: [
      { kind: 'TANK' as const, label: '', base: 2000, now: 10, max: 40, rate: 8 }, { kind: 'SPEED' as const, label: '', base: 100, now: 0, max: 12, rate: 50 }] }
    expect(refitOffer(overview, {})).toEqual({ cost: 0, minutes: 0 })
    expect(refitOffer(overview, { TANK: 20 })).toEqual({ cost: 2400, minutes: 30 })
    expect(refitOffer(overview, { SPEED: 1 }).minutes).toBe(15)
    expect(refitOffer(overview, { TANK: 40, SPEED: 12 }).minutes).toBe(100)
    expect(refitText({ SPEED: 5, TANK: 20 })).toBe('Löschwassertank +20 %, Tempo +5 %')
  })
})
