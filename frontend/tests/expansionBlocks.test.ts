import { describe, expect, it } from 'vitest'
import { blocks, offered, stageArt, together, type ExtensionState } from '@/lib/construction'
import type { Building, BuildingExtension, BuildingType } from '@/lib/types'

const extension = (key: string, more: Partial<BuildingExtension> = {}) =>
  ({ key, name: key, slots: 0, beds: 0, cells: 0, personnel: 0, staff: 0, classrooms: 0, storage: 0, bays: [], unlocks: [], requires: [], departments: [], ...more }) as unknown as BuildingExtension
const list = [
  extension('lager', { storage: 40, series: 'Lagerraum' }), extension('drohne'),
  extension('lager-2', { storage: 30, series: 'Lagerraum' }), extension('lager-3', { storage: 30, series: 'Lagerraum' }),
]
const grouped = (states: Record<string, ExtensionState>) => blocks(list, (e) => states[e.key]!)

describe('Ausbau in Blöcken', () => {
  it('groups the stages of a series and keeps the rest alone', () => {
    const [store, drone] = grouped({ lager: 'built', 'lager-2': 'open', 'lager-3': 'locked', drohne: 'open' })
    expect(store).toMatchObject({ title: 'Lagerraum', state: 'open' })
    expect([store!.current.key, store!.next?.key, store!.last?.key]).toEqual(['lager-2', 'lager-2', 'lager'])
    expect(drone).toMatchObject({ title: 'drohne', state: 'open', last: undefined })
  })

  it('shows the running work first and is built only when every stage is', () => {
    expect(grouped({ lager: 'built', 'lager-2': 'building', 'lager-3': 'locked', drohne: 'open' })[0]).toMatchObject({ state: 'building', next: undefined })
    const done = grouped({ lager: 'built', 'lager-2': 'built', 'lager-3': 'built', drohne: 'open' })[0]!
    expect([done.state, done.current.key]).toEqual(['built', 'lager-3'])
  })

  it('adds up what the stages bring', () => {
    expect(together([])).toBeUndefined()
    expect(together(list.filter((e) => e.series))!.storage).toBe(100)
    const bay = extension('a', { bays: [{ count: 3, types: ['ab-l'] }] })
    const reha = (n: number) => ({ ...bay, clinic: { stations: { REHAB: n }, income: 5 } })
    expect(together([reha(12), reha(8)])!.clinic).toMatchObject({ stations: { REHAB: 20 }, income: 10 })
    expect(stageArt({ ...reha(8), bays: [], unlocks: [] })).toBe('bed')
    expect(together([bay, bay])!.bays).toEqual([{ count: 6, types: ['ab-l'] }])
    expect(bay.bays[0]!.count).toBe(3)
  })

  it('finds a fitting picture', () => {
    const art = (more: Partial<BuildingExtension>) => stageArt(extension('x', more))
    expect([art({ storage: 1 }), art({ cells: 1 }), art({ bays: [{ count: 1, types: ['wlf'] }, { count: 3, types: ['ab-l'] }] }), art({ bays: [{ count: 1, types: ['anh-th', 'anh-mzb'] }] }),
      art({ bays: [{ count: 1, types: ['thw-anh-dle', 'thw-anh-nea-50'] }] }), art({ bays: [{ count: 1, types: ['mzgw', 'thw-anh-dle'] }] }), art({ slots: 3 })])
      .toEqual(['shelf', 'cell', 'container', 'trailer', 'trailer', 'garage', 'garage'])
  })

  it('hides what can only be chosen when building, unless the station has it', () => {
    const type = { extensions: [extension('werk', { atBuild: true }), extension('nur-werk', { requires: ['werk'] }), extension('drohne')] } as unknown as BuildingType
    const station = (extensions: string[], constructions: object[] = []) => offered({ extensions, constructions } as unknown as Building, type).map((e) => e.key)
    expect(station([])).toEqual(['drohne'])
    expect(station(['werk'])).toEqual(['werk', 'nur-werk', 'drohne'])
    expect(station([], [{ key: 'werk' }])).toEqual(['werk', 'nur-werk', 'drohne'])
  })
})
