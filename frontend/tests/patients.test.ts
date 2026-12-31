import { describe, expect, it } from 'vitest'
import { ageText, openDecisions, personStatus, usable } from '@/lib/persons'
import type { Person, TransportDestination } from '@/lib/types'

const person = (extra: Partial<Person> = {}): Person => ({
  id: 1, kind: 'PATIENT', name: 'Anna Test', needsDoctor: false, detained: false, needsTransport: true, role: 'RTW', state: 'TREATING', treatmentMs: 1, remainingMs: 1,
  condition: 'Schnittwunde', severity: 3, assessed: true, score: 0, urgent: false, worsened: 0, ...extra,
})

describe('Entscheidungen zu einem Patienten', () => {
  it('zählt, was noch offen ist', () => {
    expect(openDecisions(person())).toBe(3)
    expect(openDecisions(person({ measures: 'a,b', course: 'GO' }))).toBe(1)
    expect(openDecisions(person({ measures: 'a,b', course: 'GO', targetId: 4 }))).toBe(0)
  })
  it('bietet ohne Transport nur Maßnahmen und bei Gefangenen nur das Ziel an', () => {
    expect(openDecisions(person({ needsTransport: false }))).toBe(1)
    expect(openDecisions(person({ kind: 'PRISONER', condition: undefined, severity: undefined }))).toBe(1)
  })
  it('gibt es nur während der Versorgung', () => {
    for (const state of ['WAITING', 'READY', 'TRANSPORT', 'DONE'] as const) expect(openDecisions(person({ state }))).toBe(0)
  })
  it('zeigt ein angemeldetes Ziel im Status', () => {
    expect(personStatus(person({ targetId: 4 }), false)).toBe('Ziel angemeldet')
    expect(personStatus(person({ targetId: 4, state: 'READY' }), false)).toBe('Fährt gleich los')
  })
  it('kennt nur Ziele mit freiem Platz und Straßenverbindung', () => {
    const d = { buildingId: 1, name: 'K', suitable: true, free: 1, capacity: 1, seconds: 5, credits: 1, far: false, owner: 'OWN' } as TransportDestination
    expect([usable(d), usable({ ...d, free: 0 }), usable({ ...d, seconds: undefined })]).toEqual([true, false, false])
  })
  it('nennt bei Kindern und Jugendlichen das Alter mit dem Wort davor', () => {
    expect([ageText(0), ageText(1), ageText(13), ageText(14), ageText(18), ageText(), ageText(null as unknown as undefined)])
      .toEqual(['Baby', 'Kind, 1 Jahr', 'Kind, 13 Jahre', 'Jugendlich, 14 Jahre', '18 Jahre', '', ''])
  })
})
