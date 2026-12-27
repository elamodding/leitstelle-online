import { describe, expect, it } from 'vitest'
import { progressOf } from '@/lib/mission'
import { brakeAtJunctions, driveAt } from '@/lib/route'
import { hornOf, hornVolume } from '@/lib/siren'
import { bestOffer, pumpEffect, searchOffers, shopOffers } from '@/lib/shop'
import type { Mission, Route, VehicleType } from '@/lib/types'

const vehicle = (id: number, cost: number, capabilities = {}, requiredTrainings: object[] = []) =>
  ({ id, cost, maxCrew: id, capabilities, requiredTrainings }) as unknown as VehicleType
const types = [vehicle(1, 9000, { water: 2000, pump: 1000 }), vehicle(2, 4500, { pump: 1000 }), vehicle(3, 32000, {}, [{}]), vehicle(4, 15000, { water: 5000, pump: 2400 })]
const ids = (filter: Parameters<typeof shopOffers>[1], sort: Parameters<typeof shopOffers>[2]) =>
  shopOffers(types, filter, sort, { credits: 10_000, price: (t) => t.cost, unlocked: () => true }).map((t) => t.id)

describe('Fahrzeugkauf', () => {
  it('sorts by price ascending and by equipment descending', () => {
    expect(ids('all', 'price')).toEqual([2, 1, 4, 3])
    expect(ids('all', 'pump')).toEqual([4, 2, 1, 3])
  })

  it('filters', () => {
    expect(ids('affordable', 'price')).toEqual([2, 1])
    expect(ids('water', 'water')).toEqual([4, 1])
    expect(ids('untrained', 'price')).toEqual([2, 1, 4])
  })

  it('findet Fahrzeuge nach Name, Kategorie und Aufgabe', () => {
    const offer = (id: number, shortName: string, name: string, category: string, roles: string[] = []) =>
      ({ id, shortName, name, capabilities: { category, roles } }) as unknown as VehicleType
    const offers = [offer(1, 'LF 20', 'Löschgruppenfahrzeug', 'Löschfahrzeuge'), offer(2, 'DLK 23/12', 'Drehleiter mit Korb', 'Hubrettung', ['DL']), offer(3, 'RW', 'Rüstwagen', 'Technik')]
    const find = (text: string) => searchOffers(offers, text, (key) => (key === 'DL' ? 'Hubrettungsfahrzeug' : key)).map((o) => o.id)
    expect(find('lf20')).toEqual([1])
    expect(find('korb leiter')).toEqual([2])
    expect(find('hubrettungsf')).toEqual([2])
    expect(find('RUST')).toEqual([3])
    expect(find(' ')).toEqual([1, 2, 3])
    expect(find('boot')).toEqual([])
    const hlf = offer(4, 'HLF 20', 'Hilfeleistungslöschgruppenfahrzeug', 'Löschfahrzeuge')
    expect(bestOffer([hlf, ...offers], 'lf 20')?.id).toBe(1)
    expect(bestOffer([hlf, ...offers], 'fahrzeug')?.id).toBe(4)
    expect(bestOffer([], 'x')).toBeUndefined()
  })

  it('explains what one vehicle does when pumping', () => {
    expect(pumpEffect(2000, 5000, 3)).toBe('3 Fahrzeuge nötig')
    expect(pumpEffect(1000, 1000, 3)).toBe('reicht genau')
    expect(pumpEffect(2500, 1000, 3)).toBe('reicht, 2,5-mal so schnell')
    expect(pumpEffect(15000, 1000, 3)).toBe('reicht, 3-mal so schnell')
  })
})

describe('Abpumpen', () => {
  it('counts faster work into the progress', () => {
    const mission = { durationSeconds: 100, phases: [] as Mission['phases'], workRemainingMs: 100_000, workSpeed: 2, workEndsAt: new Date(50_000).toISOString() } as Mission
    expect(progressOf(mission, 0)).toBe(0)
    expect(progressOf(mission, 25_000)).toBe(0.5)
  })
})

describe('Blaulichtfahrt', () => {
  // Gerade nach Norden, Kreuzungen nach 20 und 40 Sekunden, Ziel nach 60.
  const times = [0, 20_000, 40_000, 60_000]
  const route: Route = { distance: 0, timeMs: 60_000, times, points: times.map((t) => [11, 50 + t / 6_000_000]), junctions: [1, 2], emergency: true }

  it('slows down at junctions and keeps the timetable', () => {
    for (const time of times) expect(brakeAtJunctions(route, time).elapsed).toBeCloseTo(time)
    expect(brakeAtJunctions(route, 10_000).pace).toBeGreaterThan(1)
    expect(brakeAtJunctions(route, 19_999).pace).toBeLessThan(0.55)
    expect(driveAt(route, 18_000).braking).toBe(true)
    expect(driveAt(route, 25_000).braking).toBe(false)
    expect(driveAt(route, 20_000).kmh).toBeLessThan(driveAt(route, 10_000).kmh / 2)
  })

  it('does not race between junctions that lie close together', () => {
    const at = Array.from({ length: 21 }, (_, i) => i * 3000)
    const town: Route = { distance: 0, timeMs: 60_000, times: at, points: at.map((t) => [11, 50 + t / 6_000_000]), junctions: at.map((_, i) => i).slice(1, -1), emergency: true }
    for (let t = 0; t < 60_000; t += 250) expect(brakeAtJunctions(town, t).pace).toBeLessThan(1.18)
    expect(brakeAtJunctions(town, 30_000).pace).toBeLessThan(0.9)
  })

  it('shows the speed at which the vehicle really moves on the map', () => {
    let meters = 0
    for (let t = 0; t < 60_000; t += 100) {
      const [a, b] = [driveAt(route, t), driveAt(route, t + 100)]
      const moved = (b.lat - a.lat) * 111_195
      meters += (a.kmh / 3.6) * 0.1
      expect(Math.abs(moved - (a.kmh / 3.6) * 0.1)).toBeLessThan(0.2)
    }
    expect(meters).toBeCloseTo(0.01 * 111_195, -1)
  })

  it('never jumps or drives backwards', () => {
    let last = 0
    for (let t = 0; t <= 60_000; t += 100) {
      const { elapsed } = brakeAtJunctions(route, t)
      expect(elapsed).toBeGreaterThanOrEqual(last)
      expect(elapsed - last).toBeLessThan(170)
      last = elapsed
    }
  })

  it('drives evenly without blue lights and on routes from older versions', () => {
    expect(brakeAtJunctions({ ...route, emergency: false }, 19_000)).toEqual({ elapsed: 19_000, pace: 1 })
    expect(brakeAtJunctions({ ...route, junctions: undefined }, 19_000)).toEqual({ elapsed: 19_000, pace: 1 })
  })

  it('chooses the horn by vehicle', () => {
    const type = (icon: string, org: string, capabilities = {}) => ({ icon, org, capabilities }) as unknown as VehicleType
    expect(hornOf(type('truck', 'fire'))).toBe('air')
    expect(hornOf(type('truck', 'police'))).toBe('electric')
    expect(hornOf(type('ambulance', 'ems'))).toBe('electric')
    expect(hornOf(type('ambulance', 'ems', { horn: 'air' }))).toBe('air')
    expect(hornOf(type('helicopter', 'ems'))).toBeUndefined()
  })

  it('is only audible close up', () => {
    expect(hornVolume(15, 0)).toBe(0)
    expect(hornVolume(16, 1)).toBe(0)
    expect(hornVolume(18, 0)).toBeGreaterThan(hornVolume(16, 0))
  })
})
