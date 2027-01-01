import { describe, expect, it } from 'vitest'
import { clinicGains, lastDays, roomStates, timeline, whereabouts } from '@/lib/clinic'
import type { ClinicDetail, ClinicPatient } from '@/lib/types'

const T = Date.parse('2026-12-27T10:00:00Z')
const at = (minutes: number) => new Date(T + minutes * 60_000).toISOString()
const patient = (id: number, steps: [string, number, number, string?][]): ClinicPatient => ({
  id, name: `P${id}`, diagnosis: 'Fraktur', severity: 2, origin: 'RESCUE', transferred: false, suitable: true, arrivedAt: at(0), endsAt: at(60), waited: 0, credits: 0,
  steps: steps.map(([station, start, end, room]) => ({ station, room, text: station, start: at(start), end: at(end) })),
})

describe('Klinikbetrieb', () => {
  const first = patient(1, [['Notaufnahme', 0, 10], ['OP', 20, 40]])
  const second = patient(2, [['Schockraum', 0, 30, 'Notaufnahme']])

  it('sagt, wo ein Patient ist und ob er wartet', () => {
    expect(whereabouts(first, T + 5 * 60_000)).toMatchObject({ waiting: false, step: { station: 'Notaufnahme' } })
    expect(whereabouts(first, T + 15 * 60_000)).toMatchObject({ waiting: true, step: { station: 'OP' } })
    expect(whereabouts(first, T + 50 * 60_000)).toEqual({ step: undefined, waiting: false })
  })

  it('zählt im Bereich, der wirklich benutzt wird', () => {
    const detail = { patients: [first, second], rooms: [{ station: 'EMERGENCY', label: 'Notaufnahme', places: 3 }, { station: 'THEATRE', label: 'OP', places: 1 }] } as unknown as ClinicDetail
    expect(roomStates(detail, T + 5 * 60_000).map((r) => [r.busy, r.waiting])).toEqual([[2, 0], [0, 0]])
    expect(roomStates(detail, T + 15 * 60_000).map((r) => [r.busy, r.waiting])).toEqual([[1, 0], [0, 1]])
  })

  it('zeichnet die Schritte auf den ganzen Aufenthalt', () => {
    const [, operation] = timeline(first, T + 30 * 60_000)
    expect(operation!.done).toBe(50)
    expect(Math.round(operation!.left)).toBe(33)
  })

  it('zeigt auch Tage ohne Betrieb', () => {
    const days = lastDays({ days: [{ day: '2026-12-26', credits: 90 }] } as unknown as ClinicDetail, T, (d) => d.credits)
    expect(days).toHaveLength(14)
    expect(days.map((d) => d.value).slice(-3)).toEqual([0, 90, 0])
  })

  it('nennt den Nutzen einer Erweiterung', () => {
    expect(clinicGains({ stations: { REHAB: 12, ISOLATION: 1 }, income: 10 })).toEqual(['+12 Rehaplätze', '+1 Isolierzimmer', '+10 % Credits für sie und für die Reha'])
    expect(clinicGains({ stations: { THEATRE: 2, SHOCK: 1 }, walkIns: 30 })).toEqual(['+2 OP-Säle', '+1 Schockraum', '+30 % Patienten, die von selbst kommen'])
    expect(clinicGains()).toEqual([])
  })
})
