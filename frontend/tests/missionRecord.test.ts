import { describe, expect, it } from 'vitest'
import { between, offset, response, timeline } from '../src/lib/missionRecord'
import { restockText } from '../src/lib/restock'
import { notReadyReason, wantsCrew } from '../src/lib/staff'
import type { MissionRecordDetail, Vehicle, VehicleType } from '../src/lib/types'

const at = (clock: string) => `2027-01-01T${clock}Z`
const unit = (vehicleId: number, extra: object) => ({ vehicleId, callsign: `Florian ${vehicleId}`, typeId: 1, alarmedAt: at('10:00:20'), transported: false, ...extra })
const detail: MissionRecordDetail = {
  mission: { id: 1, org: 'fire', keyword: 'Zimmerbrand', address: 'Teststraße 1', success: true, createdAt: at('10:00:00'), firstArrivalAt: at('10:06:00'), finishedAt: at('10:20:00'), credits: 1500 },
  measured: true, limitMinutes: 8, startedAt: at('10:07:00'), patients: 1, prisoners: 0,
  units: [
    unit(1, { departedAt: at('10:01:20'), arrivedAt: at('10:06:00'), releasedAt: at('10:20:00') }),
    unit(2, { departedAt: at('10:01:20'), arrivedAt: at('10:07:00'), releasedAt: at('10:15:00'), transported: true }),
    unit(3, { owner: 'Nachbar' }),
  ],
  reports: [{ id: 1, text: 'Nachgefordert: 1 DLK', createdAt: at('10:08:00') }],
}

describe('Einsatzbericht', () => {
  it('ordnet den Ablauf und fasst Gleichzeitiges zusammen', () => {
    expect(timeline(detail).map((s) => [s.kind, s.text])).toEqual([
      ['call', 'Teststraße 1'], ['alarm', 'Florian 1, Florian 2, Florian 3 (Nachbar)'], ['depart', 'Florian 1, Florian 2'], ['arrive', 'Florian 1'],
      ['arrive', 'Florian 2'], ['work', undefined], ['report', 'Nachgefordert: 1 DLK'], ['leave', 'Florian 2'], ['end', '1.500 Credits verdient'],
    ])
  })
  it('misst die Hilfsfrist', () => {
    expect(response(detail)).toEqual({ seconds: 360, inTime: true })
    expect(response({ ...detail, limitMinutes: 5 })?.inTime).toBe(false)
    expect(response({ ...detail, mission: { ...detail.mission, firstArrivalAt: undefined } })).toBeUndefined()
  })
  it('zeigt Abstände', () => {
    expect(offset(at('10:00:00'), at('10:03:34'))).toBe('+3:34')
    expect(offset(at('10:00:00'), at('11:03:04'))).toBe('+1:03:04')
    expect(between(at('10:00:00'), at('10:01:20'))).toBe('1 Min. 20 Sek.')
    expect(between(undefined, at('10:01:20'))).toBe('–')
  })
})

describe('Einsatzbereitschaft wiederherstellen', () => {
  const type = { org: 'fire', minCrew: 1, maxCrew: 9, requiredTrainings: [] } as unknown as VehicleType
  const vehicle = { status: 6, crew: 9, trainings: {}, restock: { work: ['HOSES', 'WATER'], until: at('11:00:00') } } as unknown as Vehicle
  it('nennt Arbeit und Ende', () => {
    expect(notReadyReason(vehicle, type, [])).toBe('Wasser auffüllen, Schläuche tauschen bis 12:00')
    expect(restockText({ restock: { work: ['DISINFECTION'] } })).toBe('Nach der Rückkehr: Desinfektion')
    expect(restockText({})).toBe('')
  })
  it('zählt dabei nicht als Fahrzeug ohne Besatzung', () => {
    expect(wantsCrew(vehicle, type)).toBe(false)
    expect(wantsCrew({ ...vehicle, restock: undefined }, type)).toBe(true)
  })
})
