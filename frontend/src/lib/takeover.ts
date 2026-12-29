import { ref } from 'vue'
import type { Blueprint, Building, BuildingType, DutyHours, EquipmentType, PlannedSite, StationReading, StationWish, VehicleMark, VehicleType } from './types'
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
  /** Leer heißt rund um die Uhr. */
  duty?: DutyHours
  reserve?: boolean
  /** Hinweis des Servers zum Dienst. */
  note?: string
  /** Funkrufname je Fahrzeug der Zeile. Leer vergibt ihn das Spiel. */
  callsigns?: string[]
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
  /** Vorgeplante Wache, aus der diese Liste kommt. */
  site?: { id: number; lat: number; lon: number }
  /** Damit hat der Spieler fehlende Fahrzeuge gemeldet. */
  ticket?: { id: number; lines: number[] }
}
export const MAX_ITEMS = 150
export const MAX_CALLSIGN = 60

/** Überlebt das Schließen des Fensters und die Wahl des Bauplatzes auf der Karte. */
export const takeover = ref<Takeover>()

let next = 0
export const newLine = (): CompareLine => ({ id: ++next, text: '', key: '', count: 1, sure: true })

export function fromReading(text: string, reading: StationReading, before?: Takeover): Takeover {
  // Beim Wechsel des Gebäudes wird neu gelesen. Von Hand geänderte Funkrufnamen bleiben dabei.
  const typed = new Map<string, (string[] | undefined)[]>()
  // Mehrere gleiche einer vorgeplanten Wache stehen in der Liste mit Anzahl, im Vergleich ohne.
  const plain = (row: string) => row.replace(/^\d+x /, '')
  for (const l of before?.lines ?? []) typed.set(plain(l.text), [...(typed.get(plain(l.text)) ?? []), l.callsigns])
  const signs = (l: StationReading['lines'][number]) => typed.get(plain(l.text))?.shift() ?? l.callsigns
  return {
    text, name: before?.name || reading.name, type: reading.type, staffing: reading.staffing, extensions: [], keep: before?.keep ?? 0, address: reading.address, site: before?.site,
    lines: reading.lines.map((l) => ({ id: ++next, text: l.text, key: l.key ?? '', count: l.count, sure: l.sure, unknown: !l.key, duty: l.duty ?? undefined, reserve: l.reserve, note: l.note ?? undefined, callsigns: signs(l) })),
  }
}

/** Vorgeplante Wache zurück in den Vergleich: je Fahrzeug eine Zeile, gleiche ohne eigenen Funkrufnamen und mit gleichem Dienst zusammen. */
export function fromSite(site: PlannedSite, nameOf: (key: string) => string): Takeover | undefined {
  if (!site.wish) return
  const { keep, plan } = site.wish
  const lines: CompareLine[] = []
  for (const { key, count, marks } of plan.items) {
    const parts = new Map<string, CompareLine>()
    for (let i = 0; i < count; i++) {
      const mark = marks?.[i]
      const same = JSON.stringify([mark?.days ?? null, !!mark?.reserve, mark?.callsign ? i : null])
      const line = parts.get(same)
      if (line) line.count++
      else parts.set(same, { id: ++next, text: mark?.callsign ? `${mark.callsign} - ${nameOf(key)}` : nameOf(key), callsigns: mark?.callsign ? [mark.callsign] : undefined, key, count: 1, sure: true, duty: mark?.days ? { days: mark.days } : undefined, reserve: !!mark?.reserve })
    }
    lines.push(...parts.values())
  }
  return {
    text: lines.map((l) => (l.count > 1 ? `${l.count}x ${l.text}` : l.text)).join('\n'), name: site.name, type: plan.type,
    staffing: plan.volunteer ? 'VOLUNTEER' : plan.kind ?? 'PROFESSIONAL', lines, extensions: plan.extensions ?? [], keep, site: { id: site.id, lat: site.lat, lon: site.lon },
  }
}

/** Nur eine Adresse statt der Liste. Fremde Seiten ruft das Spiel nicht ab. */
export const isLink = (text: string) => /^(https?:\/\/|www\.)\S+$/i.test(text.trim())

/** Auch mit einem Ersatz fehlt das eigentliche Fahrzeug noch im Spiel. */
export const missingOf = (t: Takeover) => t.lines.filter((l) => l.unknown)

export const MAX_TICKET_TEXT = 4000
export function reportText(t: Takeover, type: string, lines: CompareLine[], nameOf: (key: string) => string | undefined, version?: string): string {
  const rows = lines.map((l) => `- ${l.text}${l.key ? ` (vorerst ersetzt durch: ${nameOf(l.key) ?? l.key})` : ''}`)
  return [`Beim Übernehmen einer echten Wache kennt das Spiel ${lines.length === 1 ? 'dieses Fahrzeug' : 'diese Fahrzeuge'} noch nicht:`, '', ...rows, '', `Wache: ${t.name || type}`, `Gebäude im Spiel: ${type}`, ...(version ? [`Spielversion: ${version}`] : [])]
    .join('\n').slice(0, MAX_TICKET_TEXT)
}

/** Während der Eingabe kann ein Tag noch ohne Uhrzeit sein. */
const validDays = (duty?: DutyHours) => {
  const days = duty?.days.filter((d) => d.from && d.to) ?? []
  return days.length ? days : undefined
}

/** Gleiche Fahrzeuge aus mehreren Zeilen werden zusammengezählt, jedes behält seine Dienstzeit. */
export function wishOf(t: Takeover): StationWish {
  const items = new Map<string, { count: number; marks: VehicleMark[] }>()
  for (const l of t.lines) {
    if (!l.key || !(l.count > 0)) continue
    const item = items.get(l.key) ?? { count: 0, marks: [] }
    const count = Math.round(l.count)
    item.count += count
    // Zu viele weist der Server ohnehin ab.
    for (let i = 0; i < Math.min(count, MAX_ITEMS); i++) item.marks.push({ days: validDays(l.duty), reserve: !!l.reserve, callsign: l.callsigns?.[i]?.trim() || undefined })
    items.set(l.key, item)
  }
  const kind = t.staffing === 'VOLUNTEER' || t.staffing === 'PROFESSIONAL' ? undefined : t.staffing
  return { type: t.type, volunteer: t.staffing === 'VOLUNTEER', kind, items: [...items].map(([key, { count, marks }]) => (marks.some((m) => m.days || m.reserve || m.callsign) ? { key, count, marks } : { key, count })), extensions: t.extensions }
}

/** Was im Plan vom Üblichen abweicht, zum Beispiel „NEF: 1 als Reserve, 2 mit Dienstzeit“. */
export function marksText(wish: StationWish, nameOf: (key: string) => string): string {
  return wish.items.flatMap(({ key, marks }) => {
    const reserve = marks?.filter((m) => m.reserve).length ?? 0
    const duty = marks?.filter((m) => m.days).length ?? 0
    const parts = [reserve && `${reserve} als Reserve`, duty && `${duty} mit Dienstzeit`].filter(Boolean)
    return parts.length ? [`${nameOf(key)}: ${parts.join(', ')}`] : []
  }).join('; ')
}
/** Fahrzeuge mit eigenem Funkrufnamen. Mit `room` nur so viele je Typ, wie Platz haben, Reserve zuletzt wie auf dem Server. */
export const namedIn = (wish: StationWish, room?: (key: string) => number) => wish.items.flatMap(({ key, marks }) =>
  [...(marks ?? [])].sort((a, b) => Number(!!a.reserve) - Number(!!b.reserve) || Number(!a.callsign) - Number(!b.callsign)).slice(0, room?.(key)).flatMap((m) => (m.callsign ? [{ key, callsign: m.callsign }] : [])))
/** Funkrufnamen, die im Plan mehrmals stehen. */
export function doubled(wish: StationWish): Set<string> {
  const names = namedIn(wish).map((n) => n.callsign)
  return new Set(names.filter((n, i) => names.indexOf(n) !== i))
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
