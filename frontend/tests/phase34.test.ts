import { describe, expect, it } from 'vitest'
import { carrierProblem, courseSeconds, isAway, isHome, isOpen, missingFor, ownIn, schoolKeys, schoolTitle, taughtAt, tripText } from '@/lib/courses'
import { dutyDay, secondsText } from '@/lib/duties'
import { usefulAt } from '@/lib/staff'
import type { BuildingType, Course, Member, Training, Vehicle, VehicleType } from '@/lib/types'

const training = (key: string, requires: string[] = [], durationMinutes = 600) => ({ key, requires, durationMinutes, org: 'fire' }) as Training
const at = (time: string) => new Date(time).getTime()

describe('Lehrgänge', () => {
  it('dauern höchstens zwölf Stunden', () => {
    expect(courseSeconds(training('a'), 1, 1)).toBe(36_000)
    expect(courseSeconds(training('a'), 3, 1)).toBe(43_200)
    expect(courseSeconds(training('a'), 1, 2)).toBe(18_000)
  })
  it('nennen fehlende Voraussetzungen und nehmen bis zum Beginn auf', () => {
    expect(missingFor(training('lna', ['notarzt', 'zugfuehrer']), { trainings: ['notarzt'] })).toEqual(['zugfuehrer'])
    const course = { id: 7, training: 'lna', startsAt: '2026-12-31T10:00:00Z', endsAt: '2026-12-31T20:00:00Z' } as Course
    expect(isOpen(course, at('2026-12-31T09:59:00Z'))).toBe(true)
    expect(isOpen(course, at('2026-12-31T10:00:00Z'))).toBe(false)
    const members = [{ id: 1, course: 'lna', courseEndsAt: course.endsAt, courseId: 7 }, { id: 2, course: 'lna', courseEndsAt: course.endsAt, courseId: 8 }] as Member[]
    expect(ownIn(course, members).map((m) => m.id)).toEqual([1])
  })
  it('zeigen auch, was nur als Voraussetzung gebraucht wird', () => {
    const all = [training('notsan'), training('notarzt', ['notsan']), training('taucher')]
    const station = { key: 'ems', org: 'ems' } as BuildingType
    const types = [{ allowedBuildings: ['ems'], requiredTrainings: [{ key: 'notarzt', count: 1 }] }] as never
    expect(all.map((t) => usefulAt(t, station, types, all))).toEqual([true, true, false])
  })
})

describe('Dienstzeiten', () => {
  it('nennen Tag und Ausrückzeit in Worten', () => {
    const now = at('2026-12-31T12:00:00Z')
    expect(dutyDay('2026-12-31T18:00:00Z', now)).toBe('heute')
    expect(dutyDay('2027-01-01T18:00:00Z', now)).toBe('morgen')
    expect(dutyDay('2027-01-07T18:00:00Z', now)).toBe('Donnerstag, 7. Januar')
    expect(secondsText(0, 0)).toBe('sofort')
    expect(secondsText(20, 20)).toBe('20 Sekunden')
    expect(secondsText(10, 25)).toBe('10 bis 25 Sekunden')
  })
})

describe('Fahrt zur Schule', () => {
  const types = new Map([[1, { maxCrew: 9 }], [2, { maxCrew: 3 }]]) as Map<number, VehicleType>
  const people = (n: number) => Array.from({ length: n }, () => ({}))
  const lf = { id: 1, typeId: 1 } as Vehicle
  const elw = { id: 2, typeId: 2 } as Vehicle

  it('gibt jedem einen Platz und lässt kein Fahrzeug leer fahren', () => {
    expect(carrierProblem(people(1), [], types)).toContain('1 Person braucht ein Fahrzeug')
    expect(carrierProblem(people(5), [elw], types)).toContain('2 Personen brauchen noch einen Platz')
    expect(carrierProblem(people(5), [lf], types)).toBe('')
    expect(carrierProblem(people(10), [lf, elw], types)).toBe('')
    expect(carrierProblem(people(5), [lf, elw], types)).toContain('nicht nötig')
  })

  it('zählt Fahrzeug und Leute bis zur Rückkehr nicht zur Wache', () => {
    const vehicle = { status: 6, schoolTrip: true, courseId: 4, arriveAt: '2026-12-31T10:00:00Z' }
    expect(isHome(vehicle)).toBe(false)
    expect(isHome({ status: 6 })).toBe(true)
    expect(tripText(vehicle)).toContain('zur Schule')
    expect(tripText({ schoolTrip: true, courseId: 4 })).toContain('Wartet')
    expect(tripText({ schoolTrip: true, arriveAt: vehicle.arriveAt })).toContain('Heimweg')
    expect(tripText({})).toBe('')
    expect(isAway({ tripVehicleId: 3 })).toBe(true)
    expect(isAway({})).toBe(false)
  })

  it('gibt es auch an weiteren Schulen, die eigenen stehen vorn', () => {
    const course = (key: string, school: string, alsoAt: string[] = []) => ({ ...training(key), school, alsoAt })
    const all = [course('notarzt', 'rd', ['fw']), course('raeumen', 'kats'), course('agt', 'fw'), course('see', 'dgzrs')]
    expect(taughtAt(all, ['fw', 'kats']).map((t) => t.key)).toEqual(['agt', 'raeumen', 'notarzt'])
    expect(taughtAt(all, ['rd']).map((t) => t.key)).toEqual(['notarzt'])
  })
  it('macht aus der Feuerwehrschule auch eine Katastrophenschutzschule', () => {
    const fire = { key: 'feuerwehrschule', name: 'Feuerwehrschule', extensions: [{ key: 'kats', teaches: 'katsschule' }] } as unknown as BuildingType
    const all = [fire, { key: 'katsschule', name: 'Katastrophenschutzschule' } as BuildingType]
    expect(schoolKeys(fire, [])).toEqual(['feuerwehrschule'])
    expect(schoolKeys(fire, ['kats'])).toEqual(['feuerwehrschule', 'katsschule'])
    expect(schoolTitle(fire, [], all)).toBe('Feuerwehrschule')
    expect(schoolTitle(fire, ['kats'], all)).toBe('Feuerwehr- und Katastrophenschutzschule')
  })
})
