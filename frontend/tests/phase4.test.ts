import { describe, expect, it } from 'vitest'
import { chooseVehicles, describePreset, textOn } from '@/lib/aao'
import { countTrainings, crewProblem, notReadyReason, requiredText } from '@/lib/staff'
import { neededTrainings } from '@/lib/vehicles'
import type { AaoItem, Member, Mission, Training, TravelTime, Vehicle, VehicleRole, VehicleType } from '@/lib/types'

const type = (id: number, key: string, roles: string[], extra: Partial<VehicleType> = {}) =>
  ({ id, key, shortName: key.toUpperCase(), capabilities: { roles }, minCrew: 2, maxCrew: 9, requiredTrainings: [], ...extra }) as unknown as VehicleType
const types = [type(1, 'lf', ['LF']), type(2, 'hlf', ['LF', 'RW']), type(3, 'dlk', ['DLK'])]
const typeOf = (v: Vehicle) => types.find((t) => t.id === v.typeId)
const vehicle = (id: number, typeId: number) => ({ id, typeId }) as Vehicle
const times = (...entries: [number, number][]) =>
  new Map<number, TravelTime>(entries.map(([vehicleId, seconds]) => [vehicleId, { vehicleId, seconds, meters: 0 }]))
const role = (key: string, count = 1): AaoItem => ({ kind: 'role', key, count })
const ids = (list: Vehicle[]) => list.map((v) => v.id).sort()

describe('chooseVehicles', () => {
  it('takes the vehicles with the shortest travel time', () => {
    const fleet = [vehicle(1, 1), vehicle(2, 1), vehicle(3, 1), vehicle(4, 3)]
    const result = chooseVehicles({ items: [role('LF', 2), role('DLK')] }, fleet, times([1, 300], [2, 100], [3, 200], [4, 50]), typeOf)
    expect(ids(result.vehicles)).toEqual([2, 3, 4])
    expect(result.missing).toEqual([])
  })
  it('reports what is missing and still takes the rest', () => {
    const result = chooseVehicles({ items: [role('LF', 3), role('DLK')] }, [vehicle(1, 1)], times([1, 10]), typeOf)
    expect(ids(result.vehicles)).toEqual([1])
    expect(result.missing).toEqual([role('LF', 2), role('DLK')])
  })
  it('ignores vehicles without a road connection', () => {
    expect(chooseVehicles({ items: [role('LF')] }, [vehicle(1, 1)], times(), typeOf).missing).toEqual([role('LF')])
  })
  it.each([[[role('LF'), role('RW')]], [[role('RW'), role('LF')]]])('moves a multi-purpose vehicle to the position only it can fill', (items) => {
    const result = chooseVehicles({ items }, [vehicle(1, 1), vehicle(2, 2)], times([1, 200], [2, 100]), typeOf)
    expect(ids(result.vehicles)).toEqual([1, 2])
    expect(result.missing).toEqual([])
  })
  it('counts a vehicle once and matches exact types', () => {
    const result = chooseVehicles({ items: [{ kind: 'type', key: 'hlf', count: 1 }, role('RW')] }, [vehicle(2, 2)], times([2, 100]), typeOf)
    expect(ids(result.vehicles)).toEqual([2])
    expect(result.missing).toEqual([role('RW')])
  })
})

it('describes presets with singular and plural', () => {
  const roles: VehicleRole[] = [{ key: 'LF', label: 'Löschfahrzeug', labelPlural: 'Löschfahrzeuge' }]
  expect(describePreset([role('LF', 2), { kind: 'type', key: 'dlk', count: 1 }], roles, types)).toBe('2× Löschfahrzeuge, 1× DLK')
})

it('picks a readable text colour', () => {
  expect(textOn('#ffffff')).toBe('#111')
  expect(textOn('#f2c80f')).toBe('#111')
  expect(textOn('#1c1c1c')).toBe('#fff')
})

it('finds the trainings that are still missing', () => {
  const status = (label: string, present: number) => ({ category: 'Ausbildungen', label, required: 1, present })
  const mission = { withEnroute: [status('Notarzt', 0), status('Taucher', 1)] } as Mission
  const all = [{ key: 'notarzt', name: 'Notarzt' }, { key: 'taucher', name: 'Taucher' }] as Training[]
  expect(neededTrainings(mission, all).map((t) => t.key)).toEqual(['notarzt'])
})

describe('crew', () => {
  const trainings = [{ key: 'notarzt', name: 'Notarzt' }] as Training[]
  const nef = type(4, 'nef', ['NEF'], { requiredTrainings: [{ key: 'notarzt', count: 1 }] })
  const members = [{ trainings: ['notarzt', 'x'] }, { trainings: ['x'] }] as Member[]

  it('names missing people and trainings', () => {
    expect(requiredText(nef, trainings)).toBe('1 Notarzt')
    expect(crewProblem(1, {}, nef, trainings)).toBe('Fehlendes Personal: 1 · Fehlende Ausbildungen: 1 Notarzt')
    expect(crewProblem(2, countTrainings(members), nef, trainings)).toBe('')
    expect(countTrainings(members)).toEqual({ notarzt: 1, x: 2 })
  })
  it('explains status 6 only', () => {
    const v = { status: 6, crew: 2, trainings: {}, outOfService: false } as unknown as Vehicle
    expect(notReadyReason(v, nef, trainings)).toBe('Fehlende Ausbildungen: 1 Notarzt')
    expect(notReadyReason({ ...v, outOfService: true }, nef, trainings)).toBe('Außer Dienst')
    expect(notReadyReason({ ...v, status: 3 }, nef, trainings)).toBe('')
  })
})
