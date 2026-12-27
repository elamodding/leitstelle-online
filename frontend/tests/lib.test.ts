import { describe, expect, it } from 'vitest'
import { formatDuration, formatWay, formatNumber, formatRelative } from '@/lib/format'
import { missingLines, phaseOf, progressOf } from '@/lib/mission'
import { poseAt } from '@/lib/route'
import type { Mission, RequirementStatus, Route } from '@/lib/types'

const mission = {
  durationSeconds: 100,
  phases: [], workRemainingMs: 100_000, workSpeed: 1,
  vehiclesEnroute: 0,
  vehiclesOnSite: 0,
  queued: [], requirements: [], withEnroute: [], persons: [],
} as unknown as Mission
const need = (required: number, present: number): RequirementStatus => ({ type: 'vehicle', key: 'LF', category: 'Fahrzeuge', label: 'Löschfahrzeug', required, present })

describe('format', () => {
  it('Lange Fahrzeiten stehen ohne Sekunden in der Liste', () => {
    expect(formatWay(214)).toBe('03 Min. 34 Sek.')
    expect(formatWay(5675)).toBe('1 Std. 35 Min.')
    expect(formatWay(7199)).toBe('2 Std.')
  })

  it('formats numbers and durations in German', () => {
    expect(formatNumber(709425)).toBe('709.425')
    expect(formatDuration(214)).toBe('03 Min. 34 Sek.')
    expect(formatDuration(3600 + 65)).toBe('1 Std. 01 Min. 05 Sek.')
    expect(formatDuration(-5)).toBe('00 Min. 00 Sek.')
  })
  it('formats relative times', () => {
    const now = Date.parse('2026-01-02T12:00:00Z')
    expect(formatRelative('2026-01-02T11:59:50Z', now)).toBe('gerade eben')
    expect(formatRelative('2026-01-02T11:55:00Z', now)).toBe('vor 5 Minuten')
    expect(formatRelative('2026-01-01T12:00:00Z', now)).toBe('gestern')
  })
})

describe('poseAt', () => {
  // Erster Abschnitt langsam (nach Norden), zweiter schnell (nach Osten).
  const route: Route = { distance: 0, timeMs: 1200, points: [[11, 50], [11, 50.01], [11.01, 50.01]], times: [0, 1000, 1200] }
  it('follows segment times instead of moving uniformly', () => {
    expect(poseAt(route, 500).lat).toBeCloseTo(50.005)
    expect(poseAt(route, 500).bearing).toBeCloseTo(0)
    expect(poseAt(route, 1100).lon).toBeCloseTo(11.005)
    expect(poseAt(route, 1100).bearing).toBeCloseTo(90)
  })
  it('clamps before departure and after arrival', () => {
    expect(poseAt(route, -50)).toMatchObject({ lat: 50, lon: 11 })
    expect(poseAt(route, 9999)).toMatchObject({ lat: 50.01, lon: 11.01 })
  })
  it('handles routes without any distance', () => {
    const still: Route = { distance: 0, timeMs: 0, points: [[11, 50], [11, 50]], times: [0, 0] }
    expect(poseAt(still, 0)).toMatchObject({ lat: 50, lon: 11 })
  })
})

describe('mission', () => {
  it('derives the phase from vehicles', () => {
    expect(phaseOf(mission)).toBe('open')
    expect(phaseOf({ ...mission, vehiclesEnroute: 1, requirements: [need(1, 0)], withEnroute: [need(1, 1)] })).toBe('enroute')
    expect(phaseOf({ ...mission, vehiclesEnroute: 1, vehiclesOnSite: 1 })).toBe('working')
  })
  it('is not green while something is missing', () => {
    const lacks = { requirements: [need(2, 1)], withEnroute: [need(2, 1)] }
    expect(phaseOf({ ...mission, ...lacks, vehiclesOnSite: 1 })).toBe('short')
    expect(phaseOf({ ...mission, ...lacks, vehiclesEnroute: 1 })).toBe('short')
    expect(phaseOf({ ...mission, ...lacks })).toBe('open')
    // Der Rest ist unterwegs, aber noch nicht da.
    expect(phaseOf({ ...mission, ...lacks, vehiclesOnSite: 1, vehiclesEnroute: 1, withEnroute: [need(2, 2)] })).toBe('enroute')
  })
  it('computes progress while working and paused', () => {
    const now = Date.now()
    expect(progressOf(mission, now)).toBe(0)
    expect(progressOf({ ...mission, workEndsAt: new Date(now + 25_000).toISOString() }, now)).toBeCloseTo(0.75)
    expect(progressOf({ ...mission, workRemainingMs: 40_000, workSpeed: 1 }, now)).toBeCloseTo(0.6)
  })
  it('groups missing requirements by category', () => {
    expect(missingLines([
      { ...need(2, 0), label: 'Löschfahrzeuge', required: 2, present: 0 },
      { ...need(1, 1), label: 'Drehleiter', required: 1, present: 1 },
      { type: 'personnel', key: 'fire', category: 'Personal', label: 'Einsatzkräfte', required: 18, present: 9 },
    ])).toEqual(['Fehlende Fahrzeuge: 2 Löschfahrzeuge', 'Fehlendes Personal: 9 Einsatzkräfte'])
  })
})
