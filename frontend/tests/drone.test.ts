import { describe, expect, it } from 'vitest'
import { droneChoice, fittedType } from '@/lib/drone'
import { equippedType } from '@/lib/equipment'
import type { Vehicle, VehicleType } from '@/lib/types'

const mtf = {
  key: 'mtf-drohne', minCrew: 2, maxCrew: 11, requiredTrainings: [{ key: 'drohne', count: 2 }],
  capabilities: { roles: ['DROHNE', 'MTF'], droneSeats: 2 },
} as unknown as VehicleType
const lf = { key: 'lf-20', minCrew: 6, maxCrew: 9, requiredTrainings: [], capabilities: { roles: ['LF'] } } as unknown as VehicleType

describe('MTF Drohne', () => {
  it('ist mit Drohne eine Drohneneinheit für zwei', () => {
    const type = fittedType(mtf, { drone: true })
    expect(type.maxCrew).toBe(2)
    expect(type.capabilities.roles).toEqual(['DROHNE'])
    expect(type.requiredTrainings).toHaveLength(1)
  })
  it('ist ohne Drohne ein MTF für elf und braucht keine Drohnensteuerer', () => {
    const type = equippedType(mtf, { drone: false, equipment: [] } as unknown as Vehicle, new Map())!
    expect(type.maxCrew).toBe(11)
    expect(type.capabilities.roles).toEqual(['MTF'])
    expect(type.requiredTrainings).toEqual([])
  })
  it('lässt andere Fahrzeuge in Ruhe', () => {
    expect(droneChoice(lf)).toBe(false)
    expect(fittedType(lf, { drone: false })).toBe(lf)
  })
})
