import { describe, expect, it } from 'vitest'
import vehicleTypes from '@seed/vehicle-types.json'
import { vehicleIcon } from '@/lib/icons'
import { byCategory } from '@/lib/shop'
import { formatKm } from '@/lib/format'
import { breathingNeed, notReadyReason } from '@/lib/staff'
import type { Vehicle, VehicleType } from '@/lib/types'

const engine = { org: 'fire', minCrew: 6, maxCrew: 9, requiredTrainings: [] } as unknown as VehicleType
const vehicle = (extra: Partial<Vehicle>) => ({ status: 6, crew: 9, trainings: { agt: 5 }, outOfService: false, ...extra }) as Vehicle

describe('Freiwillige Feuerwehr', () => {
  it('needs breathing apparatus wearers, but never more than there are seats', () => {
    expect(breathingNeed(engine, 2)).toBe(2)
    expect(breathingNeed({ ...engine, maxCrew: 1 }, 2)).toBe(1)
    expect(breathingNeed({ ...engine, org: 'ems' }, 2)).toBe(0)
    expect(breathingNeed({ ...engine, maxCrew: 2, requiredTrainings: [{ key: 'drohne', count: 2 }] }, 2)).toBe(0)
  })

  it('explains why a vehicle is not ready', () => {
    expect(notReadyReason(vehicle({ trainings: { agt: 1 } }), engine, [], 2)).toBe('Auf der Wache gibt es keine 2 AGT')
    expect(notReadyReason(vehicle({ unavailableUntil: '2026-01-01T12:00:00Z' }), engine, [], 2)).toContain('Keine Besatzung gefunden')
    expect(notReadyReason(vehicle({ outOfService: true }), engine, [], 2)).toBe('Außer Dienst')
    expect(notReadyReason(vehicle({ status: 2 }), engine, [], 2)).toBe('')
  })
})

describe('Blaulicht', () => {
  it('has two beacons on every vehicle, also helicopters and uploaded pictures', () => {
    for (const icon of ['truck', 'helicopter', 'img:3']) {
      expect(vehicleIcon(icon, 'fire').match(/class="beacon"/g)).toHaveLength(2)
    }
  })
})

describe('Kaufübersicht', () => {
  const type = (id: number, category?: string, order?: number) => ({ id, capabilities: { category, order } }) as VehicleType

  it('groups by category in the order of the list and keeps the order inside', () => {
    const groups = byCategory([type(1), type(2, 'Tanklöschfahrzeuge', 2001), type(3, 'Eigene'), type(5, 'Löschfahrzeuge', 1002), type(4, 'Löschfahrzeuge', 1001)])
    expect(groups.map((g) => [g.name, g.types.map((t) => t.id)])).toEqual([
      ['Löschfahrzeuge', [5, 4]], ['Tanklöschfahrzeuge', [2]], ['Eigene', [3]], ['Weitere Fahrzeuge', [1]],
    ])
  })

  it('knows category and place of every fire vehicle', () => {
    const fire = (vehicleTypes as { org: string; capabilities: { category?: string; order?: number } }[]).filter((t) => t.org === 'fire')
    expect(fire.length).toBeGreaterThan(75)
    for (const t of fire) {
      expect(t.capabilities.category).toBeTruthy()
      expect(t.capabilities.order).toBeGreaterThan(0)
    }
  })
})

describe('Einsatzradius', () => {
  it('is written in kilometres', () => {
    expect(formatKm(3000)).toBe('3 km')
    expect(formatKm(2500)).toBe('2,5 km')
  })
})
