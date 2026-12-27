import { ref } from 'vue'
import type { Blueprint, Building, BuildingType, EquipmentType, StationReading, StationWish, VehicleType } from './types'
import { byCategory, type Offer } from './shop'

/** Eine Zeile im Vergleich. `key` leer = nicht übernehmen. */
export interface CompareLine {
  id: number
  /** Wie es in der Liste stand, leer bei selbst ergänzten. */
  text: string
  key: string
  count: number
  sure: boolean
  /** Beim Lesen passte nichts aus dem Spiel dazu. */
  unknown?: boolean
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
  /** Damit hat der Spieler fehlende Fahrzeuge gemeldet. */
  ticket?: { id: number; lines: number[] }
}
export const MAX_ITEMS = 100

/** Überlebt das Schließen des Fensters und die Wahl des Bauplatzes auf der Karte. */
export const takeover = ref<Takeover>()

let next = 0
export const newLine = (): CompareLine => ({ id: ++next, text: '', key: '', count: 1, sure: true })

export function fromReading(text: string, reading: StationReading, before?: Takeover): Takeover {
  return {
    text, name: before?.name || reading.name, type: reading.type, staffing: reading.staffing, extensions: [], keep: before?.keep ?? 0, address: reading.address,
    lines: reading.lines.map((l) => ({ id: ++next, text: l.text, key: l.key ?? '', count: l.count, sure: l.sure, unknown: !l.key })),
  }
}

/** Nur eine Adresse statt der Liste. Fremde Seiten ruft das Spiel nicht ab. */
export const isLink = (text: string) => /^(https?:\/\/|www\.)\S+$/i.test(text.trim())

/** Auch mit einem Ersatz fehlt das eigentliche Fahrzeug noch im Spiel. */
export const missingOf = (t: Takeover) => t.lines.filter((l) => l.unknown)

export const MAX_TICKET_TEXT = 4000
export function reportText(t: Takeover, type: string, lines: CompareLine[], nameOf: (key: string) => string | undefined): string {
  const rows = lines.map((l) => `- ${l.text}${l.key ? ` (vorerst ersetzt durch: ${nameOf(l.key) ?? l.key})` : ''}`)
  return [`Beim Übernehmen einer echten Wache kennt das Spiel ${lines.length === 1 ? 'dieses Fahrzeug' : 'diese Fahrzeuge'} noch nicht:`, '', ...rows, '', `Wache: ${t.name || type}`, `Gebäude im Spiel: ${type}`]
    .join('\n').slice(0, MAX_TICKET_TEXT)
}

/** Gleiche Fahrzeuge aus mehreren Zeilen werden zusammengezählt. */
export function wishOf(t: Takeover): StationWish {
  const counts = new Map<string, number>()
  for (const l of t.lines) if (l.key && l.count > 0) counts.set(l.key, (counts.get(l.key) ?? 0) + Math.round(l.count))
  const kind = t.staffing === 'VOLUNTEER' || t.staffing === 'PROFESSIONAL' ? undefined : t.staffing
  return { type: t.type, volunteer: t.staffing === 'VOLUNTEER', kind, items: [...counts].map(([key, count]) => ({ key, count })), extensions: t.extensions }
}
export const totalOf = (wish: StationWish) => wish.items.reduce((sum, i) => sum + i.count, 0)

/** Was ohne diesen Schritt auch wegfällt, wie es der Server rechnet: Erweiterungen ohne Voraussetzung, Fahrzeuge ohne Freischaltung. */
export function dependsOn(key: string, plan: Pick<Blueprint, 'extensions' | 'items'>, building: Pick<Building, 'extensions' | 'constructions'>, type: Pick<BuildingType, 'extensions'>): string[] {
  const there = new Set([...building.extensions, ...building.constructions.flatMap((c) => c.key ?? []), ...plan.extensions.filter((e) => e !== key)])
  const lost: string[] = []
  for (let again = true; again; ) {
    again = false
    for (const e of type.extensions) {
      if (plan.extensions.includes(e.key) && !building.extensions.includes(e.key) && there.has(e.key) && (e.requires ?? []).some((r) => !there.has(r))) {
        there.delete(e.key)
        lost.push(e.key)
        again = true
      }
    }
  }
  const offered = (item: string) => {
    const needed = type.extensions.filter((e) => e.unlocks?.includes(item))
    return !needed.length || needed.some((e) => there.has(e.key))
  }
  return [...lost, ...plan.items.filter((i) => i.left && i.key !== key && !offered(i.key)).map((i) => i.key)]
}

/** Bringt dieser Schritt Stellplätze, die für noch fehlende Fahrzeuge oder Ausrüstung gebraucht werden könnten? */
export function givesRoom(key: string, plan: Pick<Blueprint, 'items'>, type: Pick<BuildingType, 'extensions'>): boolean {
  const extension = type.extensions.find((e) => e.key === key)
  return plan.items.some((i) => i.left > 0) && (key === 'level' || !!extension && (!!extension.slots || !!extension.bays?.length || !!extension.storage))
}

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
