import { describe, expect, it } from 'vitest'
import { carriersFor, neededTrainings, offersFor, planCourses, tripsOf, withBasics, type Offer, type PlanData } from '@/lib/courseplan'
import type { StationNeed } from '@/lib/staffing'
import type { Building, BuildingType, GlobalSchool, Member, School, Training, Vehicle, VehicleType } from '@/lib/types'

const training = (key: string, more: Partial<Training> = {}) => ({ key, name: key.toUpperCase(), school: 'feuerwehrschule', alsoAt: [], requires: [], cost: 1000, durationMinutes: 60, active: true, ...more }) as unknown as Training
const agt = training('agt')
const gf = training('gf', { requires: ['agt'] })
const member = (id: number, buildingId: number, trainings: string[] = [], more: Partial<Member> = {}) => ({ id, buildingId, name: `P${id}`, trainings, missions: 0, ...more }) as Member
const vehicle = (id: number, buildingId: number, more: Partial<Vehicle> = {}) => ({ id, buildingId, typeId: 1, status: 2, callsign: `F${id}`, ...more }) as Vehicle
const need = (id: number, key: string, missing: number, learning = 0) => ({ id, building: { name: `Wache ${id}` }, vehicles: [], gaps: [{ key, name: key, missing, learning }] }) as unknown as StationNeed
const offer = (rooms: number, seats = 10, more: Partial<Offer> = {}): Offer => ({ key: 's1', schoolId: 1, name: 'Schule', kind: 'own', price: 1000, rooms: Array.from({ length: rooms }, () => ({ seats })), ...more })
const data = (members: Member[], vehicles: Vehicle[], offers: Offer[]): PlanData => ({ members, vehicles, offers: () => offers, trainings: [agt, gf], vehicleType: () => ({ maxCrew: 9 }) as VehicleType })
const none = () => ({ school: {}, off: new Set<string>() })
const crew = (station: number, count: number, trainings: string[] = []) => Array.from({ length: count }, (_, i) => member(station * 100 + i, station, trainings))

describe('Lehrgänge aus der Wachenübersicht', () => {
  it('legt die Leute mehrerer Wachen in einen Lehrgang', () => {
    const [p] = planCourses([need(1, 'agt', 3), need(2, 'agt', 2)], [agt], data([...crew(1, 5), ...crew(2, 5)], [vehicle(1, 1), vehicle(2, 2)], [offer(2)]), none())
    expect(p!.courses).toHaveLength(1)
    expect(p!.courses[0]!.groups.map((g) => [g.people.length, g.carriers.map((v) => v.id)])).toEqual([[3, [1]], [2, [2]]])
    expect(p).toMatchObject({ people: 5, cost: 5000, open: [] })
  })

  it('nimmt weitere Lehrsäle und sagt, wer keinen Platz bekommt', () => {
    const stations = [need(1, 'agt', 6), need(2, 'agt', 6), need(3, 'agt', 6)]
    const [p] = planCourses(stations, [agt], data([1, 2, 3].flatMap((s) => crew(s, 6)), [1, 2, 3].map((s) => vehicle(s, s)), [offer(2, 7)]), none())
    expect(p!.courses.map((c) => c.groups.reduce((n, g) => n + g.people.length, 0))).toEqual([7, 6])
    expect(p!.open).toMatchObject([{ missing: 5, reason: 'die Schule hat keinen Platz mehr' }])
  })

  it('schickt niemanden doppelt, kein Fahrzeug zu zwei Schulen und teilt die Lehrsäle auf', () => {
    const station = { ...need(1, 'agt', 1), gaps: [{ key: 'agt', missing: 1, learning: 0 }, { key: 'gf', missing: 1, learning: 0 }] } as unknown as StationNeed
    const both = data([member(1, 1), member(2, 1, ['agt'])], [vehicle(1, 1), vehicle(2, 1)], [offer(1)])
    const plans = planCourses([station], [agt, gf], both, none())
    expect(plans.map((p) => p.people)).toEqual([1, 0])
    const wide = planCourses([station], [agt, gf], { ...both, offers: () => [offer(2)] }, none())
    expect(wide.map((p) => p.courses[0]!.groups[0]!.people[0]!.id)).toEqual([1, 2])
    expect(new Set(wide.map((p) => p.courses[0]!.groups[0]!.carriers[0]!.id)).size).toBe(2)
  })

  it('nennt den Grund: Vorbildung, unterwegs oder kein Fahrzeug', () => {
    const reason = (members: Member[], vehicles: Vehicle[], t = gf) => planCourses([need(1, t.key, 1)], [t], data(members, vehicles, [offer(1)]), none())[0]!.open[0]!.reason
    expect(reason([member(1, 1)], [vehicle(1, 1)])).toBe('braucht vorher: AGT')
    expect(reason([member(1, 1, [], { vehicleId: 1 })], [vehicle(1, 1, { status: 3 })], agt)).toContain('unterwegs')
    expect(reason([member(1, 1)], [vehicle(1, 1, { status: 4 })], agt)).toContain('kein Fahrzeug')
  })

  it('zählt laufende Lehrgänge mit und lässt Abgewähltes weg', () => {
    expect(neededTrainings([need(1, 'agt', 2, 2), need(2, 'gf', 1)], [agt, gf]).map((t) => t.key)).toEqual(['gf'])
    const [p] = planCourses([need(1, 'agt', 1), need(2, 'agt', 1)], [agt], data([...crew(1, 2), ...crew(2, 2)], [vehicle(1, 1), vehicle(2, 2)], [offer(1)]), { school: {}, off: new Set(['agt|1']) })
    expect(p!.courses[0]!.groups.map((g) => g.station.id)).toEqual([2])
  })

  it('hält die Grenzen je Anmeldung ein', () => {
    const ids = Array.from({ length: 25 }, (_, i) => i + 1)
    const all = (o: Offer) => planCourses(ids.map((i) => need(i, 'agt', 1)), [agt], data(ids.map((i) => member(i, i)), ids.map((i) => vehicle(i, i)), [o]), none())[0]!
    const fixed = all(offer(1, 50, { kind: 'global', rooms: [{ seats: 50, courseId: 7 }] }))
    expect(fixed.courses.map((c) => tripsOf(c).map((t) => t.length))).toEqual([[20, 5]])
    expect(all(offer(2, 50)).courses.map((c) => tripsOf(c).map((t) => t.length))).toEqual([[20], [5]])
  })

  it('bevorzugt die Besatzung, der die Ausbildung fehlt', () => {
    const station = { ...need(1, 'agt', 1), vehicles: [{ id: 2, gaps: [{ key: 'agt', missing: 1 }] }] } as unknown as StationNeed
    const [p] = planCourses([station], [agt], data([member(1, 1), member(2, 1, [], { vehicleId: 2 })], [vehicle(1, 1), vehicle(2, 1)], [offer(1)]), none())
    expect(p!.courses[0]!.groups[0]!.people.map((m) => m.id)).toEqual([2])
  })

  it('wählt so wenige Fahrzeuge wie möglich', () => {
    const seats = (v: Vehicle) => ({ 1: 9, 2: 3, 3: 6 })[v.id] ?? 0
    const cars = [vehicle(1, 1), vehicle(2, 1), vehicle(3, 1), vehicle(4, 1)]
    expect(carriersFor(crew(1, 2), cars, seats).map((v) => v.id)).toEqual([2])
    expect(carriersFor(crew(1, 11), cars, seats).map((v) => v.id)).toEqual([1, 3])
  })

  it('findet eigene, freigegebene und globale Schulen mit freien Plätzen', () => {
    const type = () => ({ key: 'feuerwehrschule', extensions: [] }) as unknown as BuildingType
    const school = { id: 1, typeId: 1, name: 'Eigene', extensions: [], classrooms: 2, seats: 10, courses: [{}] } as unknown as Building
    const shared = { ...school, id: 2, userId: 9, owner: 'Ina', name: 'Ihre', sharedRooms: 1, courseFee: 200, courses: [] } as unknown as School
    const full = { ...shared, id: 3, courses: [{ userId: 5 }] } as unknown as School
    const global = { id: 4, name: 'Team', active: true, courses: [{ id: 7, training: 'agt', startsAt: '2030-01-01T10:00:00Z', participants: 4, seats: 10, price: 500 }, { id: 8, training: 'agt', startsAt: '2020-01-01T10:00:00Z', participants: 0, seats: 10, price: 500 }] } as unknown as GlobalSchool
    const list = offersFor(agt, { own: [school], members: [shared, full], global: [global] }, type, Date.parse('2026-01-01'))
    expect(list.map((o) => [o.key, o.price, o.rooms.length])).toEqual([['g4', 500, 1], ['s1', 1000, 1], ['s2', 1200, 1]])
    expect(list[0]!.rooms[0]).toMatchObject({ courseId: 7, seats: 6 })
  })

  it('bietet zuerst die Grundlage an und danach, was darauf aufbaut', () => {
    const all = [training('notsan', { name: 'Notfallsanitäter' }), training('na', { name: 'Notarzt', requires: ['notsan'] }), training('lna', { name: 'Leitender Notarzt', requires: ['na'] })]
    const plan = (members: Member[], key = 'na', only?: string) => {
      const stations = withBasics([need(1, key, 1, members.filter((m) => m.course === key).length)], members, all, only)
      return planCourses(stations, neededTrainings(stations, all), { ...data(members, [vehicle(1, 1)], [offer(2)]), trainings: all }, none())
    }
    const chosen = (plans: ReturnType<typeof plan>) => plans.map((p) => [p.training.key, p.courses.flatMap((c) => c.groups.flatMap((g) => g.people.map((m) => m.id)))])
    expect(chosen(plan(crew(1, 3), 'na', 'na'))).toEqual([['notsan', [100]], ['na', []]])
    expect(plan(crew(1, 3))[1]!.open[0]!.reason).toBe('braucht vorher: Notfallsanitäter')
    // Sitzt schon jemand im ersten Lehrgang, kommt kein zweiter dazu.
    const learning = plan([member(1, 1, [], { course: 'notsan' }), member(2, 1)])
    expect(chosen(learning)).toEqual([['na', []]])
    expect(learning[0]!.open[0]!.reason).toContain('läuft noch')
    expect(chosen(plan([member(1, 1, ['notsan']), member(2, 1)]))).toEqual([['na', [1]]])
    expect(chosen(plan(crew(1, 2), 'lna'))).toEqual([['notsan', [100]], ['na', []], ['lna', []]])
    expect(withBasics([need(1, 'lna', 1)], crew(1, 2), all)[0]!.gaps.map((g) => [g.key, g.missing, g.before])).toEqual([['lna', 1, undefined], ['na', 1, ['Leitender Notarzt']], ['notsan', 1, ['Notarzt']]])
  })
})
