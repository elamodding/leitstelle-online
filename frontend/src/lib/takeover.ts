import { ref } from 'vue'
import type { BuildingType, EquipmentType, StationReading, StationWish, VehicleType } from './types'
import { byCategory, type Offer } from './shop'

/** Eine Zeile im Vergleich. `key` leer = nicht übernehmen. */
export interface CompareLine {
  id: number
  /** Wie es in der Liste stand, leer bei selbst ergänzten. */
  text: string
  key: string
  count: number
  sure: boolean
}
export interface Takeover {
  text: string
  name: string
  type: string
  staffing: string
  lines: CompareLine[]
  extensions: string[]
  keep: number
  address?: string
}
export const MAX_ITEMS = 100

/** Überlebt das Schließen des Fensters und die Wahl des Bauplatzes auf der Karte. */
export const takeover = ref<Takeover>()

let next = 0
export const newLine = (): CompareLine => ({ id: ++next, text: '', key: '', count: 1, sure: true })

export function fromReading(text: string, reading: StationReading, before?: Takeover): Takeover {
  return {
    text, name: before?.name || reading.name, type: reading.type, staffing: reading.staffing, extensions: [], keep: before?.keep ?? 0, address: reading.address,
    lines: reading.lines.map((l) => ({ id: ++next, text: l.text, key: l.key ?? '', count: l.count, sure: l.sure })),
  }
}

/** Gleiche Fahrzeuge aus mehreren Zeilen werden zusammengezählt. */
export function wishOf(t: Takeover): StationWish {
  const counts = new Map<string, number>()
  for (const l of t.lines) if (l.key && l.count > 0) counts.set(l.key, (counts.get(l.key) ?? 0) + Math.round(l.count))
  const kind = t.staffing === 'VOLUNTEER' || t.staffing === 'PROFESSIONAL' ? undefined : t.staffing
  return { type: t.type, volunteer: t.staffing === 'VOLUNTEER', kind, items: [...counts].map(([key, count]) => ({ key, count })), extensions: t.extensions }
}
export const totalOf = (wish: StationWish) => wish.items.reduce((sum, i) => sum + i.count, 0)

const KINDS = { TRAILER: 'Anhänger', CONTAINER: 'Abrollbehälter', MODULE: 'Rollcontainer' }
/** Was es in diesem Gebäude mit allen Ausbauten gibt, für die Auswahl je Zeile. */
export function choicesFor(type: BuildingType, vehicles: VehicleType[], equipment: EquipmentType[]): { name: string; types: Offer[] }[] {
  const here = <T extends Offer>(t: T) => t.active && t.allowedBuildings.includes(type.key)
  const goods = equipment.filter(here)
  return [
    ...byCategory(vehicles.filter(here)),
    ...(Object.keys(KINDS) as (keyof typeof KINDS)[]).map((kind) => ({ name: KINDS[kind], types: goods.filter((e) => e.kind === kind) as Offer[] })),
  ].filter((g) => g.types.length)
}
