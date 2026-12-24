import { formatFactor, formatNumber } from './format'
import type { VehicleType } from './types'

export const waterOf = (type: VehicleType) => Number(type.capabilities.water ?? 0)
export const pumpOf = (type: VehicleType) => Number(type.capabilities.pump ?? 0)

export type ShopSort = 'price' | 'water' | 'pump' | 'crew'
export const SHOP_SORTS: { key: ShopSort; label: string }[] = [
  { key: 'price', label: 'Preis' },
  { key: 'water', label: 'Wassertank' },
  { key: 'pump', label: 'Pumpenleistung' },
  { key: 'crew', label: 'Besatzung' },
]

export type ShopFilter = 'all' | 'affordable' | 'water' | 'pump' | 'untrained'
export const SHOP_FILTERS: { key: ShopFilter; label: string }[] = [
  { key: 'all', label: 'Alle' },
  { key: 'affordable', label: 'Bezahlbar' },
  { key: 'water', label: 'Mit Wassertank' },
  { key: 'pump', label: 'Mit Pumpe' },
  { key: 'untrained', label: 'Ohne Lehrgang' },
]

/** Reihenfolge der Kategorien in der Kaufübersicht. Eigene Kategorien aus dem Admin-Bereich folgen danach. */
export const CATEGORIES = ['Löschfahrzeuge', 'Tanklöschfahrzeuge', 'Hubrettungsfahrzeuge', 'Rüst- und Kranfahrzeuge', 'Gerätewagen',
  'Logistikfahrzeuge', 'Wechselladerfahrzeuge', 'Führungs- und Mannschaftsfahrzeuge']
const OTHER = 'Weitere Fahrzeuge'
export const categoryOf = (type: VehicleType) => type.capabilities.category || OTHER

/** Fahrzeuge je Kategorie, die Reihenfolge innerhalb bleibt. Fahrzeuge ohne Kategorie stehen am Ende. */
export function byCategory(types: VehicleType[]): { name: string; types: VehicleType[] }[] {
  const groups = new Map<string, VehicleType[]>()
  for (const type of types) groups.set(categoryOf(type), [...(groups.get(categoryOf(type)) ?? []), type])
  const rank = (name: string) => (name === OTHER ? Infinity : CATEGORIES.includes(name) ? CATEGORIES.indexOf(name) : CATEGORIES.length)
  return [...groups].map(([name, list]) => ({ name, types: list }))
    .sort((a, b) => (rank(a.name) === rank(b.name) ? a.name.localeCompare(b.name, 'de') : rank(a.name) - rank(b.name)))
}

/** Preis aufsteigend, alles andere absteigend. Gleichstand entscheidet der Preis. */
export function shopOffers(types: VehicleType[], filter: ShopFilter, sort: ShopSort, credits: number, price: (type: VehicleType) => number): VehicleType[] {
  const shown: Record<ShopFilter, (type: VehicleType) => boolean> = {
    all: () => true,
    affordable: (t) => price(t) <= credits,
    water: (t) => waterOf(t) > 0,
    pump: (t) => pumpOf(t) > 0,
    untrained: (t) => !t.requiredTrainings.length,
  }
  const value: Record<ShopSort, (type: VehicleType) => number> = { price: () => 0, water: waterOf, pump: pumpOf, crew: (t) => t.maxCrew }
  return types.filter(shown[filter]).sort((a, b) => value[sort](b) - value[sort](a) || price(a) - price(b) || a.id - b.id)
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
