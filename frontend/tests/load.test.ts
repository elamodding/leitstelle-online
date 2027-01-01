import { describe, expect, it } from 'vitest'
import { loadChoices, swapLoad } from '@/lib/equipment'
import type { Building, EquipmentType, Vehicle, VehicleType } from '@/lib/types'

const type = (id: number, key: string, kind: EquipmentType['kind'], carriers: string[], load = 0, size = 1) =>
  ({ id, key, shortName: key, kind, carriers, size, capabilities: { load } }) as unknown as EquipmentType
const ruest = type(1, 'ab-ruest', 'CONTAINER', ['wlf'])
const mulde = type(2, 'ab-mulde', 'CONTAINER', ['wlf'])
const mobil = type(3, 'ab-mobil', 'CONTAINER', ['wlf'], 2)
const anhaenger = type(4, 'anh', 'TRAILER', ['lf'])
const schlauch = type(5, 'rc-schlauch', 'MODULE', ['ab-mobil', 'gw-l'])
const equipment = new Map([ruest, mulde, mobil, anhaenger, schlauch].map((t) => [t.id, t]))
const wlf = { key: 'wlf', capabilities: {} } as unknown as VehicleType
const vehicle = (id: number, status = 2) => ({ id, status, equipment: [] }) as unknown as Vehicle
const building = (...items: [id: number, typeId: number, vehicleId?: number, dropped?: boolean][]) =>
  ({ equipment: items.map(([id, typeId, vehicleId, dropped]) => ({ id, typeId, vehicleId, dropped })) }) as unknown as Building

describe('Ladung beim Alarmieren wechseln', () => {
  it('bietet Passendes einmal je Typ an, Freies vor dem von anderen Fahrzeugen', () => {
    const { loaded, options } = loadChoices(vehicle(10), wlf, building([1, 1, 10], [2, 2, 11], [3, 2], [4, 3, 11], [5, 4]), [vehicle(10), vehicle(11)], equipment)
    expect(loaded.map((c) => c.item.id)).toEqual([1])
    expect(options.CONTAINER.map((c) => c.item.id)).toEqual([3, 4])
    expect(options.CONTAINER[1]!.from?.id).toBe(11)
    expect(options.TRAILER).toEqual([])
  })
  it('lässt weg, was unterwegs ist oder an einer Einsatzstelle steht', () => {
    const { options } = loadChoices(vehicle(10), wlf, building([2, 2, 11], [3, 3, undefined, true]), [vehicle(10), vehicle(11, 3)], equipment)
    expect(options.CONTAINER).toEqual([])
  })
  it('behält Rollcontainer nur, wenn sie danach noch Platz haben', () => {
    const house = building([1, 3, 10], [2, 5, 10], [3, 3], [4, 1])
    const { loaded } = loadChoices(vehicle(10), wlf, house, [vehicle(10)], equipment)
    const ids = (next: Parameters<typeof swapLoad>[2]) => swapLoad(loaded, 'CONTAINER', next, wlf).map((c) => c.item.id)
    expect(ids({ item: house.equipment[2]!, type: mobil })).toEqual([3, 2])
    expect(ids({ item: house.equipment[3]!, type: ruest })).toEqual([4])
    expect(ids(undefined)).toEqual([])
  })
})
