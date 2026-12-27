import { describe, expect, it } from 'vitest'
import { postTaken, postWorthwhile, treatingType } from '@/lib/treatment'
import type { Mission, VehicleType } from '@/lib/types'

const now = Date.parse('2027-01-01T12:00:00Z')
const type = { capabilities: { roles: ['GWSAN'], treatmentPlaces: 6 } } as VehicleType
const persons = (list: object[]) => ({ major: false, global: false, persons: list }) as unknown as Mission

describe('Behandlungsplatz', () => {
  it('versorgt erst nach dem Aufbau mehrere Patienten', () => {
    expect(treatingType(type, { postAt: '2027-01-01T12:01:00Z' }, now)).toBe(type)
    const ready = treatingType(type, { postAt: '2027-01-01T11:59:00Z' }, now)!
    expect(ready.capabilities.persons).toBe(6)
    expect(ready.capabilities.roles).toEqual(['GWSAN', 'RTW'])
  })

  it('lohnt sich ab genug Patienten oder bei Großlagen', () => {
    const two = persons([{ kind: 'PATIENT' }, { kind: 'PATIENT' }, { kind: 'PRISONER' }])
    expect(postWorthwhile(two, 3)).toBe(false)
    expect(postWorthwhile(two, 2)).toBe(true)
    expect(postWorthwhile({ ...two, major: true }, 3)).toBe(true)
    expect(postWorthwhile({ ...two, keyword: 'Krankentransport vom Behandlungsplatz' }, 2)).toBe(false)
  })

  it('zählt Übergebene und selbst Versorgte', () => {
    expect(postTaken(persons([
      { postId: 1, state: 'ADMITTED' }, { postId: 1, state: 'DONE' }, { vehicleId: 1, state: 'TREATING' }, { vehicleId: 2, state: 'TREATING' },
    ]), 1)).toBe(2)
  })
})
