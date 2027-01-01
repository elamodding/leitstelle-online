import { describe, expect, it } from 'vitest'
import { controlGains, handledToday, inTraining, levelOf, onCourse, onShift, quotaOf, shareOf, toNextLevel, trainingShare } from '@/lib/dispatchers'
import type { Dispatcher } from '@/lib/types'

const person: Dispatcher = {
  id: 1, name: 'Kim Beispiel', hiredAt: '2026-12-31T10:00:00Z', trainedAt: '2026-12-31T16:00:00Z', day: '2026-12-31', handled: 3,
  experience: 0, shift: 'ALWAYS', lead: false,
}
const limits = {
  dispatchPerDay: 5, dispatchCredits: 0.5, dispatchLevel2: 15, dispatchLevel3: 50, dispatchLevel4: 120, dispatchLevel5: 250, dispatchLevelMissions: 1, dispatchLevelCredits: 0.02,
  dispatchLeadMissions: 1, dispatchFocusCredits: 0.1,
}
const gear = { desks: 5, perDay: 3, speed: 0, credits: 10, training: 0, turnout: 0, courses: true }
const at = (time: string) => new Date(time).getTime()

describe('Disponenten', () => {
  it('sind erst nach der Ausbildung bereit', () => {
    expect(inTraining(person, at('2026-12-31T15:59:00Z'))).toBe(true)
    expect(inTraining(person, at('2026-12-31T16:00:00Z'))).toBe(false)
    expect(trainingShare(person, at('2026-12-31T13:00:00Z'))).toBe(0.5)
    expect(trainingShare({ ...person, trainedAt: person.hiredAt }, at('2026-12-31T10:00:00Z'))).toBe(1)
  })
  it('beginnen um Mitternacht nach deutscher Zeit von vorn', () => {
    expect(handledToday(person, at('2026-12-31T22:59:00Z'))).toBe(3)
    expect(handledToday(person, at('2026-12-31T23:01:00Z'))).toBe(0)
    expect(handledToday({ ...person, day: undefined, handled: 0 }, at('2026-12-31T12:00:00Z'))).toBe(0)
  })
  it('steigen mit der Erfahrung auf', () => {
    expect(levelOf(person, limits)).toBe(1)
    expect(toNextLevel({ ...person, experience: 49 }, limits)).toBe(1)
    expect(levelOf({ ...person, experience: 50 }, limits)).toBe(3)
    expect(toNextLevel({ ...person, experience: 250 }, limits)).toBeUndefined()
  })
  it('schaffen mit Leitung und Ausstattung mehr', () => {
    const chief = { ...person, experience: 50, lead: true }
    const control = { kind: 'ILS' as const, dispatchers: [person, chief], gear, rules: { mode: 'AWAY' as const, waitMinutes: 5, orgs: [], reserve: 0, maxKm: 0, minCredits: 0, newMissions: true, cover: false } }
    expect(quotaOf(person, control, limits)).toBe(9)
    expect(quotaOf(chief, control, limits)).toBe(11)
    expect(shareOf({ ...chief, focus: 'fire' }, gear, limits, 'fire')).toBeCloseTo(0.74)
    expect(shareOf({ ...chief, focus: 'fire' }, gear, limits, 'ems')).toBeCloseTo(0.64)
  })
  it('arbeiten in ihrer Schicht, auch über Mitternacht', () => {
    const night = { ...person, shift: 'NIGHT' as const }
    expect(onShift(night, at('2026-12-31T22:30:00Z'))).toBe(true)
    expect(onShift(night, at('2026-12-31T05:30:00Z'))).toBe(false)
    expect(onShift({ ...person, shift: 'EARLY' }, at('2026-12-31T05:30:00Z'))).toBe(true)
    expect(onCourse({ ...person, focus: 'fire', focusUntil: '2026-12-31T16:00:00Z' }, at('2026-12-31T15:00:00Z'))).toBe(true)
  })
  it('zeigen nur, was die Ausstattung bringt', () => {
    expect(controlGains({ desks: 5 })).toEqual(['+5 Arbeitsplätze für Disponenten'])
    expect(controlGains()).toEqual([])
  })
})
