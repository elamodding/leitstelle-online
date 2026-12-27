import { describe, expect, it } from 'vitest'
import { clash, fitting, planTime } from '@/lib/plans'
import type { MissionPlan, RequirementStatus, Vehicle, VehicleType } from '@/lib/types'

const plan = (id: number, startsAt: string, more: Partial<MissionPlan> = {}): MissionPlan => ({
  id, keyword: `Auftrag ${id}`, description: '', org: 'fire', address: '', lat: 52.5, lon: 13.4, buildingId: 1, startsAt, minutes: 120, credits: 1, needs: [], accepted: true, shifts: [[], []], ...more,
})

describe('Einsatzplanung', () => {
  it('erkennt Fahrzeuge, die zur selben Zeit schon eingeteilt sind', () => {
    const mine = plan(1, '2026-12-27T18:00:00Z')
    const same = plan(2, '2026-12-27T19:00:00Z', { shifts: [[7], []] })
    expect(clash(7, mine, [mine, same])?.id).toBe(2)
    expect(clash(8, mine, [mine, same])).toBeUndefined()
    expect(clash(7, mine, [mine, { ...same, accepted: false }])).toBeUndefined()
    expect(clash(7, mine, [mine, { ...same, startsAt: '2026-12-27T20:00:00Z' }])).toBeUndefined()
  })

  it('zählt jede Schicht nur für ihre Zeit', () => {
    const mine = plan(1, '2026-12-27T19:00:00Z', { minutes: 60 })
    const split = plan(2, '2026-12-27T18:00:00Z', { shifts: [[7], [8]], reliefAt: '2026-12-27T19:00:00Z' })
    expect(clash(7, mine, [mine, split])).toBeUndefined()
    expect(clash(8, mine, [mine, split])?.id).toBe(2)
  })

  it('stellt Passendes nach Entfernung vorn an, Reserve zuletzt', () => {
    const types: Record<number, VehicleType> = { 1: { capabilities: { roles: ['LF'] } } as VehicleType, 2: { capabilities: { roles: ['RTW'] } } as VehicleType }
    const car = (id: number, typeId: number, buildingId: number, reserve = false) => ({ id, typeId, buildingId, reserve, equipment: [], trainings: {}, crew: 6 }) as unknown as Vehicle
    const need: RequirementStatus = { category: '', type: 'vehicle', key: 'LF', label: 'LF', required: 1, present: 0 }
    const places: Record<number, { lat: number; lon: number }> = { 1: { lat: 52.6, lon: 13.4 }, 2: { lat: 52.51, lon: 13.4 } }
    const pool = [car(1, 1, 1), car(2, 1, 2), car(3, 2, 2), car(4, 1, 2, true)]
    const found = fitting([need], pool, { typeOf: (v) => types[v.typeId], equipmentType: new Map() }, { lat: 52.5, lon: 13.4 }, (v) => places[v.buildingId])
    expect(found.map((v) => v.id)).toEqual([2, 1, 4])
  })

  it('nennt Tag und Zeitraum', () => {
    const now = Date.parse('2026-12-27T12:00:00Z')
    expect(planTime(plan(1, '2026-12-27T18:00:00Z'), now)).toBe('heute 19:00 bis 21:00 Uhr')
    expect(planTime(plan(1, '2026-12-28T07:15:00Z', { minutes: 0 }), now)).toBe('morgen 08:15 Uhr')
  })
})
