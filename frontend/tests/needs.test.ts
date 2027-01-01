import { describe, expect, it } from 'vitest'
import { canFollow, contribution, lacking, lackText, needRows, suggest, type Types } from '@/lib/needs'
import type { Mission, RequirementStatus, Vehicle } from '@/lib/types'

const lf: RequirementStatus = { type: 'vehicle', key: 'LF', category: 'Fahrzeuge', label: 'Löschfahrzeuge', required: 2, present: 0 }
const crew: RequirementStatus = { type: 'personnel', key: 'fire', category: 'Personal', label: 'Einsatzkräfte', required: 18, present: 0 }
const water: RequirementStatus = { type: 'capability', key: 'water', category: 'Ausstattung', label: 'Liter Wasser', required: 3000, present: 0 }
const TYPES: Record<number, object> = {
  1: { org: 'fire', capabilities: { roles: ['LF'], water: 2000 } },
  2: { org: 'fire', capabilities: { roles: ['MTF'] } },
  3: { org: 'fire', capabilities: { roles: ['TLF'], water: 4000 } },
}
const types = {
  typeOf: (v: Vehicle) => TYPES[v.typeId],
  equipmentType: new Map([[7, { minCrew: 2, requiredTrainings: [{ key: 'boot', count: 1 }], capabilities: { roles: ['BOOT'], water: 100 } }]]),
} as unknown as Types
const vehicle = (id: number, typeId: number, extra: Partial<Vehicle> = {}) => ({ id, typeId, crew: 9, trainings: {}, equipment: [], ...extra }) as unknown as Vehicle
const mission = (requirements: RequirementStatus[], withEnroute = requirements, extra: Partial<Mission> = {}) =>
  ({ requirements, withEnroute, phases: [], workRemainingMs: 1000, durationSeconds: 1, persons: [], queued: [], ...extra }) as unknown as Mission

describe('contribution', () => {
  it('counts vehicles, crew, trainings and tanks', () => {
    expect(contribution(lf, vehicle(1, 1), types)).toBe(1)
    expect(contribution(lf, vehicle(1, 2), types)).toBe(0)
    expect(contribution(crew, vehicle(1, 2, { crew: 6 }), types)).toBe(6)
    expect(contribution(water, vehicle(1, 3), types)).toBe(4000)
    expect(contribution({ ...lf, type: 'training', key: 'agt' }, vehicle(1, 1, { trainings: { agt: 4 } }), types)).toBe(4)
  })
  it('needs a crew that can use the equipment', () => {
    const boat = { ...lf, key: 'BOOT' }
    expect(contribution(boat, vehicle(1, 2, { equipment: [7] }), types)).toBe(0)
    expect(contribution(boat, vehicle(1, 2, { equipment: [7], trainings: { boot: 1 } }), types)).toBe(1)
    expect(contribution(boat, vehicle(1, 2, { equipment: [7], trainings: { boot: 1 }, crew: 1 }), types)).toBe(0)
  })
})

describe('contribution without the training', () => {
  it('keeps the simple functions', () => {
    const generator = { ...types, equipmentType: new Map([[8, { minCrew: 0, requiredTrainings: [{ key: 'nea200', count: 1 }], capabilities: { roles: ['NEA200', 'NEA'], untrainedRoles: ['NEA'] } }]]) } as unknown as Types
    const carrier = vehicle(1, 1, { equipment: [8] })
    expect(contribution({ ...lf, key: 'NEA' }, carrier, generator)).toBe(1)
    expect(contribution({ ...lf, key: 'NEA200' }, carrier, generator)).toBe(0)
    expect(contribution({ ...lf, key: 'NEA200' }, { ...carrier, trainings: { nea200: 1 } }, generator)).toBe(1)
  })
})

describe('needRows', () => {
  it('splits each requirement into here, coming, chosen and missing', () => {
    const m = mission([{ ...crew, present: 5 }], [{ ...crew, present: 8 }])
    expect(needRows(m, [vehicle(1, 1, { crew: 6 })], types)[0]).toMatchObject({ required: 18, here: 5, coming: 3, chosen: 6, missing: 4 })
  })
  it('counts the people of a volunteer station only once', () => {
    const chosen = [1, 2].map((id) => vehicle(id, 1, { buildingId: 4 }))
    expect(needRows(mission([crew]), chosen, types)[0]).toMatchObject({ chosen: 18, missing: 0 })
    expect(needRows(mission([crew]), chosen, { ...types, peopleAt: () => 11 })[0]).toMatchObject({ chosen: 11, missing: 7 })
    expect(needRows(mission([lf]), chosen, { ...types, peopleAt: () => 11 })[0]).toMatchObject({ chosen: 2, missing: 0 })
    expect(needRows(mission([crew]), [vehicle(1, 1, { missionId: 3 })], { ...types, peopleAt: () => 0 })[0]).toMatchObject({ chosen: 9 })
  })
  it('never counts more than required', () => {
    const m = mission([{ ...lf, present: 3 }])
    expect(needRows(m, [vehicle(1, 1)], types)[0]).toMatchObject({ here: 2, coming: 0, chosen: 0, missing: 0 })
  })
})

describe('lacking', () => {
  it('names what is still missing', () => {
    expect(lackText(lacking(mission([lf, crew], [{ ...lf, present: 1 }, { ...crew, present: 18 }])))).toBe('1 Löschfahrzeuge')
  })
  it('ignores crews once the work is done', () => {
    expect(lacking(mission([lf], [lf], { workRemainingMs: 0 }))).toEqual([])
  })
})

describe('canFollow', () => {
  const at = (id: number, missionId: number, ...next: number[]) => vehicle(id, 1, { missionId, nextMissionIds: next })
  const idle = mission([lf], [{ ...lf, present: 2 }])
  const short = mission([lf])
  const waiting = mission([lf], [{ ...lf, present: 2 }], { queued: [{ id: 5, userId: 1, typeId: 1, callsign: '' }] })
  const follows = (v: Vehicle, missions: [number, Mission][], ...others: Vehicle[]) => canFollow(v, 99, new Map(missions), new Map(others.map((o) => [o.id, o])))

  it('takes vehicles whose missions can end', () => {
    expect(follows(at(1, 10), [[10, idle]])).toBe(true)
    expect(follows(at(1, 10, 11), [[10, idle], [11, idle]])).toBe(true)
    expect(follows(at(1, 10), [])).toBe(false)
  })
  it('leaves vehicles where something is missing', () => {
    expect(follows(at(1, 10), [[10, short]])).toBe(false)
    expect(follows(at(1, 10, 11), [[10, idle], [11, short]])).toBe(false)
    expect(follows(at(1, 10), [[10, { ...idle, call: {} as Mission['call'] }]])).toBe(false)
  })
  it('never lets two missions wait for each other', () => {
    expect(follows(at(1, 10), [[10, waiting]], at(5, 99, 10))).toBe(false)
    expect(follows(at(1, 10), [[10, waiting], [12, idle]], at(5, 12, 99, 10))).toBe(false)
    expect(follows(at(1, 10), [[10, waiting], [12, idle]], at(5, 12, 10, 99))).toBe(true)
  })
  it('sees missions that wait for each other already', () => {
    const other = { ...waiting, queued: [{ id: 6, userId: 1, typeId: 1, callsign: '' }] }
    expect(follows(at(1, 10), [[10, waiting], [11, other]], at(5, 11, 10), at(6, 10, 11))).toBe(false)
  })
})

describe('suggest', () => {
  const pool = [vehicle(1, 2), vehicle(2, 1), vehicle(3, 3), vehicle(4, 1), vehicle(5, 1)]
  const ids = (m: Mission, chosen: Vehicle[] = [], from = pool) => suggest(m, chosen, from, types).map((v) => v.id)

  it('takes the nearest fitting vehicles and nothing superfluous', () => {
    expect(ids(mission([lf, crew]))).toEqual([2, 4])
    expect(ids(mission([lf, water]))).toEqual([2, 4])
  })
  it('counts what is chosen already', () => {
    expect(ids(mission([lf]), [pool[4]!])).toEqual([2])
  })
  it('leaves open what the fleet cannot provide', () => {
    expect(ids(mission([lf]), [], [vehicle(9, 1)])).toEqual([9])
    expect(ids(mission([lf]), [], [vehicle(9, 2)])).toEqual([])
  })
})
