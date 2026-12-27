import { describe, expect, it } from 'vitest'
import { phaseOf, progressOf, stageProgress, stepsOf } from '../src/lib/mission'
import type { Mission, MissionStage } from '../src/lib/types'
import { weatherEffect } from '../src/lib/weather'

const stage = (kind: MissionStage['kind'], extra: Partial<MissionStage> = {}): MissionStage => ({ kind, totalMs: 100_000, remainingMs: 100_000, speed: 1, ...extra })
const mission = (extra: Partial<Mission>) => ({
  phases: [], workRemainingMs: 300_000, durationSeconds: 300, workSpeed: 1, persons: [], queued: [], requirements: [], withEnroute: [],
  vehiclesEnroute: 0, vehiclesOnSite: 1, ...extra,
}) as unknown as Mission

describe('Abschnitte vor der Arbeit', () => {
  it('stehen im Weg des Einsatzes vor der Arbeit', () => {
    const bomb = mission({ workRemainingMs: 10_000, phases: [stage('SECURE', { remainingMs: 0 }), stage('EVACUATE'), stage('DEFUSE')] })
    expect(stepsOf(bomb)).toEqual({ steps: ['Alarmieren', 'Anfahrt', 'Sperrkreis', 'Evakuierung', 'Entschärfung', 'Arbeit', 'Fertig'], now: 3 })
    expect(stepsOf({ ...bomb, phases: bomb.phases.map((p) => ({ ...p, remainingMs: 0 })) }).now).toBe(5)
  })

  it('füllen sich mit dem Fortschritt', () => {
    expect(stageProgress(stage('SEARCH', { speed: 2, endsAt: new Date(25_000).toISOString() }), 0)).toBeCloseTo(0.5)
    expect(stageProgress(stage('SEARCH', { remainingMs: 25_000 }), 0)).toBeCloseTo(0.75)
  })

  it('lassen die Arbeit bei null beginnen', () => {
    expect(progressOf(mission({ workRemainingMs: 200_000, phases: [stage('SEARCH')] }), 0)).toBe(0)
    expect(progressOf(mission({ workRemainingMs: 150_000, phases: [stage('CLOSURE', { remainingMs: 0 })] }), 0)).toBeCloseTo(0.5)
    expect(phaseOf(mission({ vehiclesOnSite: 0, workRemainingMs: 200_000, phases: [stage('SEARCH')] }))).toBe('open')
  })
})

it('nennt nur, was das Wetter wirklich bremst', () => {
  const now = { kind: 'FOG' as const, until: '', road: 0.825, air: 1 }
  expect(weatherEffect(now)).toBe('Fahrzeuge fahren 18 % langsamer')
  expect(weatherEffect({ ...now, road: 1 })).toBe('')
})
