import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { chooseVehicles, describePreset, fitting, foldersOf, itemsFrom, STARTERS, startersFor, textOn } from '@/lib/aao'
import { countTrainings, crewProblem, notReadyReason, requiredText } from '@/lib/staff'
import { neededTrainings } from '@/lib/vehicles'
import type { AaoItem, AaoPreset, Member, Mission, Org, Training, TravelTime, Vehicle, VehicleRole, VehicleType } from '@/lib/types'

const type = (id: number, key: string, roles: string[], extra: Partial<VehicleType> = {}) =>
  ({ id, key, shortName: key.toUpperCase(), capabilities: { roles }, minCrew: 2, maxCrew: 9, requiredTrainings: [], ...extra }) as unknown as VehicleType
const types = [type(1, 'lf', ['LF']), type(2, 'hlf', ['LF', 'RW']), type(3, 'dlk', ['DLK'])]
const typeOf = (v: Vehicle) => types.find((t) => t.id === v.typeId)
const vehicle = (id: number, typeId: number) => ({ id, typeId }) as Vehicle
const times = (...entries: [number, number][]) =>
  new Map<number, TravelTime>(entries.map(([vehicleId, seconds]) => [vehicleId, { vehicleId, seconds, meters: 0 }]))
const role = (key: string, count = 1): AaoItem => ({ kind: 'role', key, count })
const ids = (list: Vehicle[]) => list.map((v) => v.id).sort()

describe('chooseVehicles', () => {
  it('takes the vehicles with the shortest travel time', () => {
    const fleet = [vehicle(1, 1), vehicle(2, 1), vehicle(3, 1), vehicle(4, 3)]
    const result = chooseVehicles({ items: [role('LF', 2), role('DLK')] }, fleet, times([1, 300], [2, 100], [3, 200], [4, 50]), typeOf)
    expect(ids(result.vehicles)).toEqual([2, 3, 4])
    expect(result.missing).toEqual([])
  })
  it('reports what is missing and still takes the rest', () => {
    const result = chooseVehicles({ items: [role('LF', 3), role('DLK')] }, [vehicle(1, 1)], times([1, 10]), typeOf)
    expect(ids(result.vehicles)).toEqual([1])
    expect(result.missing).toEqual([role('LF', 2), role('DLK')])
  })
  it('ignores vehicles without a road connection', () => {
    expect(chooseVehicles({ items: [role('LF')] }, [vehicle(1, 1)], times(), typeOf).missing).toEqual([role('LF')])
  })
  it.each([[[role('LF'), role('RW')]], [[role('RW'), role('LF')]]])('moves a multi-purpose vehicle to the position only it can fill', (items) => {
    const result = chooseVehicles({ items }, [vehicle(1, 1), vehicle(2, 2)], times([1, 200], [2, 100]), typeOf)
    expect(ids(result.vehicles)).toEqual([1, 2])
    expect(result.missing).toEqual([])
  })
  it('counts a vehicle once and matches exact types', () => {
    const result = chooseVehicles({ items: [{ kind: 'type', key: 'hlf', count: 1 }, role('RW')] }, [vehicle(2, 2)], times([2, 100]), typeOf)
    expect(ids(result.vehicles)).toEqual([2])
    expect(result.missing).toEqual([role('RW')])
  })
})

it('describes presets with singular and plural', () => {
  const roles: VehicleRole[] = [{ key: 'LF', label: 'Löschfahrzeug', labelPlural: 'Löschfahrzeuge' }]
  expect(describePreset([role('LF', 2), { kind: 'type', key: 'dlk', count: 1 }], roles, types)).toBe('2× Löschfahrzeuge, 1× DLK')
})

it('picks a readable text colour', () => {
  expect(textOn('#ffffff')).toBe('#111')
  expect(textOn('#f2c80f')).toBe('#111')
  expect(textOn('#1c1c1c')).toBe('#fff')
})

it('finds the trainings that are still missing', () => {
  const status = (label: string, present: number) => ({ category: 'Ausbildungen', label, required: 1, present })
  const mission = { withEnroute: [status('Notarzt', 0), status('Taucher', 1)] } as Mission
  const all = [{ key: 'notarzt', name: 'Notarzt' }, { key: 'taucher', name: 'Taucher' }] as Training[]
  expect(neededTrainings(mission, all).map((t) => t.key)).toEqual(['notarzt'])
})

describe('crew', () => {
  const trainings = [{ key: 'notarzt', name: 'Notarzt' }] as Training[]
  const nef = type(4, 'nef', ['NEF'], { requiredTrainings: [{ key: 'notarzt', count: 1 }] })
  const members = [{ trainings: ['notarzt', 'x'] }, { trainings: ['x'] }] as Member[]

  it('names missing people and trainings', () => {
    expect(requiredText(nef, trainings)).toBe('1 Notarzt')
    expect(crewProblem(1, {}, nef, trainings)).toBe('Fehlende Ausbildungen: 1 Notarzt')
    expect(crewProblem(2, countTrainings(members), nef, trainings)).toBe('')
    expect(countTrainings(members)).toEqual({ notarzt: 1, x: 2 })
  })
  it('explains status 6 only', () => {
    const v = { status: 6, crew: 2, trainings: {}, outOfService: false } as unknown as Vehicle
    expect(notReadyReason(v, nef, trainings)).toBe('Fehlende Ausbildungen: 1 Notarzt')
    expect(notReadyReason({ ...v, outOfService: true }, nef, trainings)).toBe('Außer Dienst')
    expect(notReadyReason({ ...v, status: 3 }, nef, trainings)).toBe('')
  })
})

describe('AAO: Alternativen, Wachen, Auffüllen und Vorschläge', () => {
  const at = (id: number, typeId: number, buildingId: number) => ({ ...vehicle(id, typeId), buildingId })
  const preset = (name: string, words: string[], orgs: AaoPreset['orgs'] = [], folder = ''): AaoPreset =>
    ({ id: 1, name, color: '#c92a2a', items: [role('LF')], folder, words, orgs, fillUp: true, direct: false })

  it('nimmt eine Alternative und achtet auf die Wache', () => {
    const either: AaoItem = { ...role('DLK'), or: [{ kind: 'role', key: 'LF' }] }
    expect(chooseVehicles({ items: [either] }, [vehicle(1, 1)], times([1, 10]), typeOf).vehicles.map((v) => v.id)).toEqual([1])
    const fixed: AaoItem = { ...role('LF'), buildingId: 7 }
    const fleet = [at(1, 1, 3), at(2, 1, 7)]
    expect(chooseVehicles({ items: [fixed] }, fleet, times([1, 10], [2, 900]), typeOf).vehicles.map((v) => v.id)).toEqual([2])
  })

  it('füllt nur auf, was noch fehlt', () => {
    const fleet = [vehicle(2, 1), vehicle(3, 1)]
    const result = chooseVehicles({ items: [role('LF', 2)] }, fleet, times([2, 10], [3, 20]), typeOf, [vehicle(1, 1)])
    expect(result.vehicles.map((v) => v.id)).toEqual([2])
    expect(result.missing).toEqual([])
    expect(chooseVehicles({ items: [role('LF')] }, fleet, times([2, 10]), typeOf, [vehicle(1, 1)]).vehicles).toEqual([])
  })

  it('stellt die genaueste Vorlage nach vorn und lässt unpassende weg', () => {
    const list = [preset('Feuer', [], ['fire']), preset('Keller', ['kellerbrand']), preset('Polizei', [], ['police']), preset('Ohne', [])]
    expect(fitting(list, { keyword: 'Kellerbrand im Mehrfamilienhaus', org: 'fire' }).map((p) => p.name)).toEqual(['Keller', 'Feuer'])
    expect(foldersOf([preset('a', [], [], 'Brand'), preset('b', []), preset('c', [], [], 'Brand')])).toEqual(['Brand'])
  })

  it('macht aus der Auswahl eine Vorlage und schlägt nur Besetzbares vor', () => {
    expect(itemsFrom([vehicle(1, 1), vehicle(2, 1)], new Map([[1, typeOf(vehicle(1, 1))!]]))).toEqual([{ kind: 'type', key: typeOf(vehicle(1, 1))!.key, count: 2 }])
    const names = startersFor([vehicle(1, 1)], typeOf, []).map((s) => s.name)
    expect(names).toEqual(['Kleinbrand', 'Technische Hilfe'])
    expect(startersFor([vehicle(1, 1)], typeOf, [preset('kleinbrand', [])]).map((s) => s.name)).toEqual(['Technische Hilfe'])
  })

  it('kennt nur Funktionen und Stichworte, die es im Spiel gibt', () => {
    const read = (file: string) => JSON.parse(readFileSync(new URL(`../../seed/${file}`, import.meta.url), 'utf8')) as { key: string; org: string; keyword: string }[]
    const known = new Set(read('vehicle-roles.json').map((r) => r.key))
    const missions = read('mission-templates.json')
    for (const s of STARTERS) {
      expect(s.items.filter((i) => !known.has(i.key))).toEqual([])
      expect(s.words.filter((w) => !missions.some((m) => s.orgs.includes(m.org as Org) && m.keyword.toLowerCase().includes(w)))).toEqual([])
    }
  })
})
