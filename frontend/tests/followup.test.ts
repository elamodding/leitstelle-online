import { describe, expect, it } from 'vitest'
import { canFollow, followsAt, followsIn } from '@/lib/courses'
import { gapsOf } from '@/lib/staffing'
import type { BuildingType, Member, Training } from '@/lib/types'

const training = (key: string, more: Partial<Training> = {}): Training => ({
  id: 1, key, name: key, org: 'ems', durationMinutes: 60, cost: 1000, school: 'rettungsschule', alsoAt: [], description: '', requires: [], active: true, ...more,
})
const medic = training('notfallsanitaeter')
const doctor = training('notarzt', { requires: ['notfallsanitaeter'], cost: 5000 })
const all = [medic, doctor, training('alt', { active: false }), training('zoll', { school: 'zollschule' })]
const station = { key: 'rettungswache', org: 'ems', extensions: [] } as unknown as BuildingType
const school = { key: 'rettungsschule', org: 'ems', extensions: [] } as unknown as BuildingType
const member = (more: Partial<Member> = {}): Member => ({ id: 1, buildingId: 1, name: 'A', trainings: [], missions: 0, ...more })

describe('Folgelehrgang', () => {
  it('zählt die laufende Ausbildung schon als bestanden', () => {
    expect(canFollow(member(), medic, doctor, station, [], all)).toBe(true)
    expect(canFollow(member(), all[3]!, doctor, station, [], all)).toBe(false)
    expect(canFollow(member({ trainings: ['notarzt'] }), medic, doctor, station, [], all)).toBe(false)
    expect(canFollow(member(), medic, medic, station, [], all)).toBe(false)
  })
  it('bietet nur an, was die Schule unterrichtet, mit ihrer Gebühr', () => {
    expect(followsAt({ typeId: 1, extensions: [] }, school, all, 200).map((o) => [o.training.key, o.price])).toEqual([['notfallsanitaeter', 1200], ['notarzt', 5200]])
  })
  it('nimmt an globalen Schulen den günstigsten Platz aus dem Plan', () => {
    expect(followsIn([{ training: 'notarzt', price: 25000, seats: 9 }, { training: 'notarzt', price: 20000, seats: 4 }], all)).toEqual([{ training: doctor, price: 20000, seats: 4 }])
  })
  it('zählt Leute mit geplantem Folgelehrgang als in Ausbildung', () => {
    expect(gapsOf({ notarzt: 2 }, [member({ course: 'notfallsanitaeter', followUp: 'notarzt' })], all)[0]).toMatchObject({ missing: 2, learning: 1 })
  })
})
