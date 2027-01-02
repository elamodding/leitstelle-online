import { describe, expect, it } from 'vitest'
import buildingTypes from '@seed/building-types.json'
import equipmentTypes from '@seed/equipment-types.json'
import vehicleTypes from '@seed/vehicle-types.json'
import { equippedType, freeTowVehicle, generalSlotsNeeded, hasTowVehicle, loadProblem, lockedBy, needsBay, storedContainers } from '@/lib/equipment'
import { byCategory, nameList, shopOffers, type Offer } from '@/lib/shop'
import { usefulAt } from '@/lib/staff'
import type { Building, BuildingType, EquipmentType, Training, Vehicle, VehicleType } from '@/lib/types'

const item = (id: number, kind: EquipmentType['kind'], carriers: string[], extra = {}) =>
  ({ id, key: `e${id}`, kind, carriers, size: kind === 'MODULE' ? 1 : 0, minCrew: 0, requiredTrainings: [], capabilities: { roles: [`R${id}`] }, ...extra }) as unknown as EquipmentType
const truck = { id: 1, key: 'wlf', capabilities: { roles: ['WLF'], load: 0 } } as unknown as VehicleType
const vehicle = (equipment: number[], extra = {}) => ({ typeId: 1, crew: 2, trainings: {}, equipment, ...extra }) as unknown as Vehicle

describe('Stellplätze', () => {
  it('puts vehicles on their own places first and moves them to make room', () => {
    const bays = [{ count: 1, types: ['a', 'b'] }, { count: 1, types: ['a'] }]
    expect(generalSlotsNeeded(bays, ['a', 'b', 'c'], [])).toBe(1)
    expect(generalSlotsNeeded([], ['a', 'b'], [])).toBe(2)
  })

  it('has no general slot for equipment', () => {
    const bays = [{ count: 1, types: ['e', 'v'] }]
    expect(generalSlotsNeeded(bays, ['v'], ['e'])).toBe(1)
    expect(generalSlotsNeeded(bays, [], ['e', 'e'])).toBe(Infinity)
    expect(generalSlotsNeeded(bays, ['x'], ['e', 'e'], 1)).toBe(2)
    expect(generalSlotsNeeded(bays, [], ['e', 'e', 'e'], 1)).toBe(Infinity)
  })
})

describe('Abrollbehälter', () => {
  it('offers what stands free at the station and fits', () => {
    const types = new Map([item(1, 'CONTAINER', ['wlf']), item(2, 'CONTAINER', ['lkw']), item(3, 'TRAILER', ['wlf'])].map((t) => [t.id, t]))
    const building = { equipment: [{ id: 1, typeId: 1 }, { id: 2, typeId: 1, vehicleId: 5 }, { id: 3, typeId: 1, dropped: { address: 'Weg 1' } }, { id: 4, typeId: 2 }, { id: 5, typeId: 3 }] } as unknown as Building
    expect(storedContainers(building, truck, types).map((c) => c.item.id)).toEqual([1])
  })
})

describe('Anhänger', () => {
  const trailer = item(1, 'TRAILER', ['wlf'])

  it('only needs a place where the building has places for it', () => {
    const type = (types: string[]) => ({ extensions: [{ bays: [{ count: 1, types }] }] }) as unknown as BuildingType
    expect(needsBay(trailer, type(['e1']))).toBe(true)
    expect(needsBay(trailer, type(['e2']))).toBe(false)
    expect(needsBay(item(2, 'CONTAINER', ['wlf']), type([]))).toBe(true)
    expect(needsBay(item(3, 'MODULE', ['wlf']), type(['e3']))).toBe(false)
  })

  it('goes to a vehicle at the station that does not pull one yet', () => {
    const fleet = [{ status: 4 }, { status: 2 }, { status: 2 }].map((v, i) => vehicle([], { ...v, id: i + 1 }))
    const building = { equipment: [{ id: 9, typeId: 1, vehicleId: 2 }] } as unknown as Building
    const find = (b: Building) => freeTowVehicle(trailer, fleet, b, new Map([[1, truck]]), new Map([[1, trailer]]))?.id
    expect(find(building)).toBe(3)
    expect(find({ equipment: [] } as unknown as Building)).toBe(2)
  })

  it('shares its towing vehicle with others, even while it is away', () => {
    const away = [vehicle([], { status: 4 })]
    expect(hasTowVehicle(trailer, away, new Map([[1, truck]]))).toBe(true)
    expect(hasTowVehicle(item(1, 'TRAILER', ['gkw']), away, new Map([[1, truck]]))).toBe(false)
    expect(hasTowVehicle(trailer, [], new Map([[1, truck]]))).toBe(false)
  })

  it('is never sold as a vehicle of its own', () => {
    expect(vehicleTypes.filter((t) => /anhänger|gespann/i.test(`${t.name} ${t.shortName}`))).toEqual([])
    const vehicles = new Set(vehicleTypes.map((t) => t.key))
    for (const t of equipmentTypes.filter((e) => e.kind === 'TRAILER')) expect(t.carriers.filter((c) => !vehicles.has(c)), t.key).toEqual([])
  })
})

describe('Ausrüstung', () => {
  const types = new Map([item(1, 'CONTAINER', ['wlf']), item(2, 'MODULE', ['e1'], { minCrew: 3 })].map((t) => [t.id, t]))

  it('adds its roles only while the crew can use it', () => {
    expect(equippedType(truck, vehicle([1]), types)?.capabilities.roles).toEqual(['WLF', 'R1'])
    expect(equippedType(truck, vehicle([1, 2]), types)?.capabilities.roles).toEqual(['WLF', 'R1'])
    expect(equippedType(truck, vehicle([1, 2], { crew: 3 }), types)?.capabilities.roles).toEqual(['WLF', 'R1', 'R2'])
    expect(equippedType(truck, vehicle([]), types)).toBe(truck)
  })

  it('explains why something cannot be loaded', () => {
    const container = item(1, 'CONTAINER', ['wlf'], { capabilities: { load: 1 } })
    const module = item(2, 'MODULE', ['e1'])
    expect(loadProblem(container, truck, [])).toBe('')
    expect(loadProblem(container, truck, [item(3, 'CONTAINER', ['wlf'])])).toContain('Abrollbehälter')
    expect(loadProblem(module, truck, [])).toBe('passt nicht')
    expect(loadProblem(module, truck, [container])).toBe('')
    expect(loadProblem(module, truck, [container, item(4, 'MODULE', ['e1'])])).toBe('Ladefläche zu klein')
  })
})

describe('Kaufmenü', () => {
  const fire = [...vehicleTypes, ...equipmentTypes].filter((t) => t.allowedBuildings.includes('feuerwache') && (t as { active?: boolean }).active !== false)
    .map((t, id) => ({ id, ...t })) as unknown as Offer[]

  it('follows the order of the overview', () => {
    const list = shopOffers(fire, 'all', 'list', { credits: 0, price: (o) => o.cost, unlocked: () => true })
    const names = byCategory(list).map((g) => g.name)
    expect(names.slice(0, 2)).toEqual(['Löschfahrzeuge', 'Tanklöschfahrzeuge'])
    expect(names.indexOf('Rollcontainer')).toBeGreaterThan(5)
  })

  it('names the extension a vehicle still needs', () => {
    const type = { ...buildingTypes.find((t) => t.key === 'feuerwache')! } as unknown as BuildingType
    type.extensions = type.extensions.map((e) => ({ ...e, unlocks: e.unlocks ?? [] }))
    const extension = type.extensions.find((e) => e.unlocks.length)!
    const building = (extensions: string[]) => ({ extensions }) as unknown as Building
    expect(lockedBy(extension.unlocks[0]!, building([]), type).map((e) => e.key)).toContain(extension.key)
    expect(lockedBy(extension.unlocks[0]!, building([extension.key]), type)).toEqual([])
    expect(lockedBy('gibt-es-nicht', building([]), type)).toEqual([])
  })

  it('shortens long lists of names', () => {
    const offers = ['a', 'b', 'c'].map((key) => ({ key, shortName: key.toUpperCase() })) as Offer[]
    expect(nameList(['a', 'b', 'c'], offers, 2)).toBe('A / B und 1 weitere')
    expect(nameList(['a', 'x'], offers, 4)).toBe('A / x')
  })
})

describe('Lehrgänge', () => {
  it('are open to stations that may own a vehicle needing them', () => {
    const training = { key: 'notarzt', org: 'ems' } as Training
    const station = { key: 'feuerwache', org: 'fire' } as BuildingType
    const nef = { allowedBuildings: ['feuerwache'], requiredTrainings: [{ key: 'notarzt', count: 1 }] }
    expect(usefulAt(training, station, [])).toBe(false)
    expect(usefulAt(training, station, [nef])).toBe(true)
    expect(usefulAt(training, { ...station, org: 'ems' }, [])).toBe(true)
  })
})
