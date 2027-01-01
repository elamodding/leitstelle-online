import { describe, expect, it } from 'vitest'
import { arrangeMissions, phaseOf, waitsForTransport } from '@/lib/mission'
import { isAtScene, mayMeetDoctor, personsAtScene, personStatus, treatmentProgress } from '@/lib/persons'
import type { Mission, Person, PersonKind, Vehicle } from '@/lib/types'

function person(extra: Partial<Person> = {}): Person {
  return {
    id: 1,
    kind: 'PATIENT',
    name: 'Anna Test',
    needsDoctor: false, detained: false,
    needsTransport: true,
    role: 'RTW',
    state: 'WAITING',
    treatmentMs: 10_000,
    remainingMs: 10_000,
    assessed: true,
    score: 0,
    urgent: false,
    worsened: 0,
    ...extra,
  }
}

function mission(id: number, extra: Partial<Mission> = {}): Mission {
  return {
    id,
    keyword: `Einsatz ${id}`,
    address: 'Teststraße 1',
    credits: 100,
    durationSeconds: 100,
    phases: [], workRemainingMs: 100_000, workSpeed: 1,
    vehiclesEnroute: 0,
    vehiclesOnSite: 0,
    persons: [],
    queued: [],
    requirements: [],
    withEnroute: [],
    ...extra,
  } as Mission
}

describe('personsAtScene', () => {
  const states: Person['state'][] = ['WAITING', 'TREATING', 'READY', 'TRANSPORT', 'HANDOVER', 'ADMITTED', 'DONE']

  it('counts only persons who have not left', () => {
    expect(states.filter((state) => isAtScene(person({ state })))).toEqual(['WAITING', 'TREATING', 'READY'])
  })

  it('filters by kind', () => {
    const m = mission(1, {
      persons: [person(), person({ id: 2, kind: 'PRISONER' }), person({ id: 3, state: 'DONE' })],
    })
    expect(personsAtScene(m).map((p) => p.id)).toEqual([1, 2])
    expect(personsAtScene(m, 'PRISONER').map((p) => p.id)).toEqual([2])
  })
})

describe('treatmentProgress', () => {
  const now = Date.parse('2026-12-22T12:00:00Z')
  const until = (ms: number) => new Date(now + ms).toISOString()

  it('follows the end time while treating and freezes while interrupted', () => {
    expect(treatmentProgress(person({ state: 'TREATING', treatedUntil: until(2_500) }), now)).toBe(0.75)
    expect(treatmentProgress(person({ remainingMs: 4_000 }), now)).toBeCloseTo(0.6)
  })

  it('stays between 0 and 1 and is complete afterwards', () => {
    expect(treatmentProgress(person({ state: 'TREATING', treatedUntil: until(-5_000) }), now)).toBe(1)
    expect(treatmentProgress(person({ state: 'TREATING', treatedUntil: until(20_000) }), now)).toBe(0)
    expect(treatmentProgress(person({ state: 'READY', remainingMs: 0 }), now)).toBe(1)
    expect(treatmentProgress(person({ state: 'TRANSPORT' }), now)).toBe(1)
  })
})

describe('personStatus', () => {
  it('names the missing vehicles, the doctor only while treatment is open', () => {
    expect(personStatus(person(), false)).toBe('Wir benötigen: RTW')
    expect(personStatus(person({ needsDoctor: true }), false)).toBe('Wir benötigen: RTW, NEF')
    expect(personStatus(person({ needsDoctor: true }), true)).toBe('Wir benötigen: RTW')
    expect(personStatus(person({ needsDoctor: true, remainingMs: 0 }), false)).toBe('Wir benötigen: RTW')
    expect(personStatus(person({ role: 'FUSTW', kind: 'PRISONER' }), false)).toBe('Wir benötigen: FuStW')
  })

  it('names only the doctor when the vehicle is already there', () => {
    expect(personStatus(person({ needsDoctor: true }), false, true)).toBe('Wir benötigen: NEF')
    expect(personStatus(person(), false, true)).toBe('Wartet auf Versorgung')
    expect(personStatus(person({ needsDoctor: true }), true, true)).toBe('Wartet auf Versorgung')
  })

  it('describes every later state', () => {
    expect(personStatus(person({ state: 'TREATING' }), false)).toBe('Wird versorgt')
    expect(personStatus(person({ state: 'TREATING', kind: 'PRISONER' }), false)).toBe('Wird festgenommen')
    expect(personStatus(person({ state: 'READY' }), false)).toBe('Wartet auf Transportziel')
    expect(personStatus(person({ state: 'TRANSPORT' }), false)).toBe('Transport läuft')
    expect(personStatus(person({ state: 'HANDOVER' }), false)).toBe('Wird übergeben')
    expect(personStatus(person({ state: 'ADMITTED', buildingId: 5 }), false)).toBe('Im Krankenhaus')
    expect(personStatus(person({ state: 'ADMITTED', buildingId: 5, kind: 'PRISONER' }), false)).toBe('In Gewahrsam')
    expect(personStatus(person({ state: 'DONE' }), false)).toBe('Vor Ort versorgt')
  })
})

describe('phaseOf and waitsForTransport', () => {
  const later = '2026-12-22T12:00:00Z'

  it('stays "working" while the work runs without a vehicle on site', () => {
    expect(phaseOf(mission(1, { workEndsAt: later }))).toBe('working')
    expect(phaseOf(mission(1, { workEndsAt: later, vehiclesEnroute: 1 }))).toBe('working')
    expect(phaseOf(mission(1, { vehiclesEnroute: 1 }))).toBe('enroute')
    expect(phaseOf(mission(1))).toBe('open')
  })

  it('waits for transport only after the work is done', () => {
    expect(waitsForTransport(mission(1, { workRemainingMs: 0, workSpeed: 1 }))).toBe(true)
    expect(waitsForTransport(mission(1, { workRemainingMs: 0, workSpeed: 1, workEndsAt: later }))).toBe(false)
    expect(waitsForTransport(mission(1))).toBe(false)
  })
})

describe('arrangeMissions with a persons filter', () => {
  const list = [
    mission(1),
    mission(2, { persons: [person()] }),
    mission(3, { persons: [person({ kind: 'PRISONER' })], vehiclesOnSite: 1 }),
    mission(4, { persons: [person({ state: 'TRANSPORT' })] }),
  ]
  const ids = (persons?: PersonKind[], phases: ('open' | 'working')[] = []) =>
    arrangeMissions(list, {
      phases: new Set(phases),
      persons: persons && new Set(persons),
      search: '',
      sort: 'oldest',
      stations: [],
    }).map((m) => m.id)

  it('shows everything without a filter', () => {
    expect(ids()).toEqual([1, 2, 3, 4])
    expect(ids([])).toEqual([1, 2, 3, 4])
  })

  it('shows missions with any of the chosen kinds still on site', () => {
    expect(ids(['PATIENT'])).toEqual([2])
    expect(ids(['PRISONER'])).toEqual([3])
    expect(ids(['PATIENT', 'PRISONER'])).toEqual([2, 3])
  })

  it('combines with the phase filter', () => {
    expect(ids(['PATIENT', 'PRISONER'], ['working'])).toEqual([3])
  })
})

describe('mayMeetDoctor', () => {
  const now = Date.parse('2027-01-01T12:00:00Z')
  const doctor = (minutes: number, extra: Partial<Vehicle> = {}) => ({ status: 3, arriveAt: new Date(now + minutes * 60_000).toISOString(), ...extra }) as Vehicle
  const waiting = person({ needsDoctor: true })

  const may = (who: Person, onSite: boolean, doctors: Vehicle[], others: Person[] = [], least = 240) => mayMeetDoctor(who, [who, ...others], onSite, doctors, least, now)

  it('bietet das Rendezvous nur an, wenn der Notarzt noch weit weg ist', () => {
    expect(may(waiting, false, [doctor(12)])).toBe(true)
    expect(may(waiting, false, [doctor(2)])).toBe(false)
    expect(may(waiting, false, [])).toBe(false)
    expect(may(waiting, true, [doctor(12)])).toBe(false)
    expect(may(waiting, false, [doctor(12, { doctorDue: new Date(now).toISOString() })])).toBe(false)
  })
  it('gilt nicht ohne Transport und nicht doppelt', () => {
    expect(may(person({ needsDoctor: true, needsTransport: false }), false, [doctor(12)])).toBe(false)
    expect(may(person({ needsDoctor: true, rendezvous: true }), false, [doctor(12)])).toBe(false)
  })
  it('verspricht jeden Notarzt nur einmal', () => {
    const other = person({ id: 99, needsDoctor: true })
    expect(may(waiting, false, [doctor(12)], [other])).toBe(false)
    expect(may(waiting, false, [doctor(12), doctor(15)], [other])).toBe(true)
    expect(may(waiting, false, [doctor(12)], [person({ id: 99, needsDoctor: true, rendezvous: true, state: 'TREATING' })])).toBe(false)
  })
  it('richtet sich nach der Einstellung des Teams', () => {
    expect(may(waiting, false, [doctor(12)], [], 0)).toBe(false)
    expect(may(waiting, false, [doctor(2)], [], 60)).toBe(true)
  })
})
