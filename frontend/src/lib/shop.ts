import { formatFactor, formatNumber } from './format'
import type { EquipmentType, VehicleType } from './types'

/** Was die Kaufübersicht anbietet: Fahrzeuge und die Ausrüstung, die sie mitnehmen. */
export type Offer = VehicleType | EquipmentType
export const isEquipment = (offer: Offer): offer is EquipmentType => 'kind' in offer

export const waterOf = (offer: Offer) => Number(offer.capabilities.water ?? 0)
export const pumpOf = (offer: Offer) => Number(offer.capabilities.pump ?? 0)
/** Weitere Mengen und Plätze, die ein Fahrzeug zum Bedarf eines Einsatzes beiträgt. */
const AMOUNTS: Record<string, string> = {
  foam: 'l Schaummittel', powder: 'kg Löschpulver', co2: 'kg Kohlendioxid', search: 'Punkte Suchleistung', tow: 'Plätze zum Abschleppen', care: 'Betreuungsplätze',
  evac: 'Plätze zur Evakuierung', meals: 'warme Mahlzeiten', drinkwater: 'l Trinkwasser', fuel: 'l Kraftstoff', bridge: 'm Brücke',
}
export const amountsOf = (offer: Offer) => Object.entries(AMOUNTS)
  .flatMap(([key, label]) => (Number(offer.capabilities[key as keyof Offer['capabilities']] ?? 0) > 0 ? [`${formatNumber(Number(offer.capabilities[key as keyof Offer['capabilities']]))} ${label}`] : []))
export const crewOf = (offer: Offer) => (isEquipment(offer) ? 0 : offer.maxCrew)
const orderOf = (offer: Offer) => offer.capabilities.order ?? Infinity

export type ShopSort = 'list' | 'price' | 'water' | 'pump' | 'crew'
export const SHOP_SORTS: { key: ShopSort; label: string }[] = [
  { key: 'list', label: 'Übersicht' },
  { key: 'price', label: 'Preis' },
  { key: 'water', label: 'Wassertank' },
  { key: 'pump', label: 'Pumpenleistung' },
  { key: 'crew', label: 'Besatzung' },
]

export type ShopFilter = 'all' | 'unlocked' | 'affordable' | 'water' | 'pump' | 'untrained'
export const SHOP_FILTERS: { key: ShopFilter; label: string }[] = [
  { key: 'all', label: 'Alle' },
  { key: 'unlocked', label: 'Freigeschaltet' },
  { key: 'affordable', label: 'Bezahlbar' },
  { key: 'water', label: 'Mit Wassertank' },
  { key: 'pump', label: 'Mit Pumpe' },
  { key: 'untrained', label: 'Ohne Lehrgang' },
]

const OTHER = 'Weitere Fahrzeuge'
export const categoryOf = (offer: Offer) => offer.capabilities.category || OTHER

/**
 * Angebote je Kategorie, die Reihenfolge innerhalb bleibt. Die Kategorien folgen ihrer kleinsten Ordnungsnummer, die
 * sich im Admin-Bereich ändern lässt. Was keine Kategorie hat, steht am Ende.
 */
export function byCategory<T extends Offer>(offers: T[]): { name: string; types: T[] }[] {
  const groups = new Map<string, T[]>()
  for (const offer of offers) groups.set(categoryOf(offer), [...(groups.get(categoryOf(offer)) ?? []), offer])
  const rank = (name: string) => (name === OTHER ? 1 : 0)
  const first = (list: T[]) => Math.min(...list.map(orderOf))
  return [...groups].map(([name, types]) => ({ name, types, first: first(types) }))
    .sort((a, b) => rank(a.name) - rank(b.name) || (a.first === b.first ? a.name.localeCompare(b.name, 'de') : a.first - b.first))
    .map(({ name, types }) => ({ name, types }))
}

export interface ShopRules {
  credits: number
  price: (offer: Offer) => number
  unlocked: (offer: Offer) => boolean
}

/** Übersicht und Preis aufsteigend, alles andere absteigend. Gleichstand entscheidet der Preis. */
export function shopOffers<T extends Offer>(offers: T[], filter: ShopFilter, sort: ShopSort, { credits, price, unlocked }: ShopRules): T[] {
  const shown: Record<ShopFilter, (offer: T) => boolean> = {
    all: () => true,
    unlocked,
    affordable: (o) => price(o) <= credits,
    water: (o) => waterOf(o) > 0,
    pump: (o) => pumpOf(o) > 0,
    untrained: (o) => !o.requiredTrainings.length,
  }
  const list = offers.filter(shown[filter])
  const byPrice = (a: T, b: T) => price(a) - price(b) || a.id - b.id
  if (sort === 'list') return list.sort((a, b) => (orderOf(a) === orderOf(b) ? byPrice(a, b) : orderOf(a) - orderOf(b)))
  const value: Record<Exclude<ShopSort, 'list'>, (offer: T) => number> = { price: () => 0, water: waterOf, pump: pumpOf, crew: crewOf }
  return list.sort((a, b) => value[sort](b) - value[sort](a) || byPrice(a, b))
}

/** Nur Buchstaben und Ziffern, damit „lf20“ auch „LF 20“ findet. */
const bare = (text: string) => text.toLocaleLowerCase('de').normalize('NFD').replace(/[^\p{L}\p{N}]/gu, '')

/** Treffer enthalten jedes Wort der Suche in Name, Kategorie oder dem, als was sie zählen. */
export function searchOffers<T extends Offer>(offers: T[], text: string, roleLabel: (key: string) => string): T[] {
  const words = text.split(/\s+/).map(bare).filter(Boolean)
  if (!words.length) return offers
  return offers.filter((o) => {
    const fields = [o.shortName, o.name, categoryOf(o), ...(o.capabilities.roles ?? []).map(roleLabel)].map(bare)
    return words.every((w) => fields.some((f) => f.includes(w)))
  })
}

/** Der Treffer, der am ehesten gemeint ist: Bei „LF 20“ das LF 20 und nicht das HLF 20. */
export function bestOffer<T extends Offer>(hits: T[], text: string): T | undefined {
  const wanted = bare(text)
  return hits.find((o) => bare(o.shortName) === wanted) ?? hits.find((o) => bare(o.shortName).startsWith(wanted)) ?? hits[0]
}

/** Übliche Abpump-Einsätze zum Vergleich, in Litern pro Minute. */
export const PUMP_EXAMPLES = [
  { label: 'Keller', amount: 1000 },
  { label: 'Baugrube', amount: 3000 },
  { label: 'Lagerhalle', amount: 5000 },
]

/** Was ein einzelnes Fahrzeug bei einem Abpump-Einsatz ausrichtet. */
export function pumpEffect(pump: number, amount: number, maxFactor: number): string {
  if (pump < amount) return `${formatNumber(Math.ceil(amount / pump))} Fahrzeuge nötig`
  const factor = Math.min(maxFactor, pump / amount)
  return factor > 1 ? `reicht, ${formatFactor(factor)}-mal so schnell` : 'reicht genau'
}

/** Kurznamen zu Schlüsseln, ab `limit` gekürzt. */
export function nameList(keys: string[], types: Offer[], limit: number): string {
  const names = keys.map((key) => types.find((t) => t.key === key)?.shortName ?? key)
  return names.length > limit ? `${names.slice(0, limit).join(' / ')} und ${names.length - limit} weitere` : names.join(limit > 4 ? ', ' : ' / ')
}
