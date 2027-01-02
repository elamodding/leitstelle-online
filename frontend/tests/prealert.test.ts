import { describe, expect, it } from 'vitest'
import { canPrealert, isPrealerted, prealertMinutes, prealertText } from '@/lib/prealert'
import type { Vehicle } from '@/lib/types'

const now = Date.parse('2027-01-02T12:00:00Z')
const vehicle = (readyAt: string, until: string) => ({ status: 2, prealert: { readyAt, until } }) as Vehicle

describe('Voralarm', () => {
  it('zählt angefangene Minuten und sagt, ob die Besatzung schon fertig ist', () => {
    expect(prealertText(vehicle('2027-01-02T12:00:30Z', '2027-01-02T12:14:20Z'), now)).toBe('Voralarmiert, die Besatzung macht sich fertig, noch 15 Minuten')
    expect(prealertText(vehicle('2027-01-02T11:59:00Z', '2027-01-02T12:00:40Z'), now)).toBe('Voralarmiert und abfahrbereit, noch 1 Minute')
  })

  it('endet ohne Meldung vom Server', () => {
    const over = vehicle('2027-01-02T11:45:00Z', '2027-01-02T12:00:00Z')
    expect([isPrealerted(over, now), prealertMinutes(over, now), prealertText(over, now), canPrealert(over, now)]).toEqual([false, 0, '', true])
  })

  it('geht nur einsatzbereit auf der Wache und nicht doppelt', () => {
    const ready = { status: 2 } as Vehicle
    expect(canPrealert(ready, now)).toBe(true)
    for (const change of [{ status: 6 }, { status: 1 }, { missionId: 4 }, { stagingId: 2 }, { schoolTrip: true }, { offDuty: true }, { prealert: { readyAt: '', until: '2027-01-02T12:01:00Z' } }]) {
      expect(canPrealert({ ...ready, ...change } as Vehicle, now)).toBe(false)
    }
  })
})
