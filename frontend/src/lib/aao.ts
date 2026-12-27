import type { AaoItem, AaoKind, AaoPreset, Mission, TravelTime, Vehicle, VehicleRole, VehicleType } from './types'

/** Der eigentliche Eintrag und alles, was ihn ebenso erfüllt. */
export const kindsOf = (item: AaoItem): AaoKind[] => [{ kind: item.kind, key: item.key }, ...(item.or ?? [])]

/** `type` kommt samt verladener Ausrüstung, so zählt auch das Boot auf dem Anhänger. */
export const matchesItem = (item: AaoItem, vehicle: Pick<Vehicle, 'buildingId'>, type: VehicleType | undefined) =>
  (!item.buildingId || item.buildingId === vehicle.buildingId)
  && kindsOf(item).some((k) => (k.kind === 'type' ? type?.key === k.key : (type?.capabilities.roles?.includes(k.key) ?? false)))

export function kindLabel({ kind, key }: AaoKind, roles: VehicleRole[], types: VehicleType[], plural = false): string {
  if (kind === 'type') return types.find((t) => t.key === key)?.shortName ?? key
  const role = roles.find((r) => r.key === key)
  return (plural ? role?.labelPlural : role?.label) ?? key
}

export const itemLabel = (item: AaoItem, roles: VehicleRole[], types: VehicleType[]) =>
  kindsOf(item).map((k) => kindLabel(k, roles, types, item.count > 1)).join(' oder ')

export const describePreset = (items: AaoItem[], roles: VehicleRole[], types: VehicleType[], station?: (id: number) => string | undefined) =>
  items.map((i) => `${i.count}× ${itemLabel(i, roles, types)}${i.buildingId && station ? ` von ${station(i.buildingId) ?? 'einer abgerissenen Wache'}` : ''}`).join(', ')

/** Ob die Vorlage zu diesem Einsatz gedacht ist. Ohne Stichwort und Organisation wird sie nie vorgeschlagen. */
export function fits(preset: Pick<AaoPreset, 'words' | 'orgs'>, mission: Pick<Mission, 'keyword' | 'org'>): boolean {
  if (!preset.words.length && !preset.orgs.length) return false
  const keyword = mission.keyword.toLowerCase()
  return (!preset.orgs.length || preset.orgs.some((org) => org === mission.org))
    && (!preset.words.length || preset.words.some((word) => keyword.includes(word.toLowerCase())))
}

/** Je länger das passende Stichwort, desto genauer ist die Vorlage gemeint. */
export function fitting(presets: AaoPreset[], mission: Pick<Mission, 'keyword' | 'org'>): AaoPreset[] {
  const keyword = mission.keyword.toLowerCase()
  const precision = (p: AaoPreset) => Math.max(0, ...p.words.filter((w) => keyword.includes(w.toLowerCase())).map((w) => w.length))
  return presets.filter((p) => fits(p, mission)).sort((a, b) => precision(b) - precision(a))
}

/**
 * Wählt zu einer Vorlage die Fahrzeuge mit der kürzesten Fahrzeit. Ein Fahrzeug zählt nur einmal, auch wenn es
 * mehrere Funktionen hat. Fehlt für eine Position ein Fahrzeug, rückt ein schon verplantes auf eine andere Position,
 * falls dort Ersatz bereitsteht. So bleibt nur offen, was der Fuhrpark wirklich nicht hergibt.
 *
 * `present` ist schon ausgewählt, unterwegs oder vor Ort. Beim Auffüllen besetzt es zuerst die Positionen.
 */
export function chooseVehicles<P extends { id: number; typeId: number; buildingId?: number }>(
  preset: Pick<AaoPreset, 'items'>,
  candidates: Vehicle[],
  times: ReadonlyMap<number, TravelTime>,
  typeOf: (vehicle: Vehicle) => VehicleType | undefined,
  present: P[] = [],
): { vehicles: Vehicle[]; missing: AaoItem[] } {
  const seconds = (v: Vehicle) => times.get(v.id)?.seconds ?? 0
  const nearest = candidates.filter((v) => times.has(v.id)).sort((a, b) => seconds(a) - seconds(b) || a.id - b.id)
  const there = new Set(present as unknown as Vehicle[])
  const pool = [...there, ...nearest]
  const suitable = new Map(preset.items.map((item) => [item, pool.filter((v) => matchesItem(item, v, typeOf(v)))]))
  const used = new Map<Vehicle, AaoItem>()

  function place(item: AaoItem, tried: Set<Vehicle>): boolean {
    const options = suitable.get(item) ?? []
    const free = options.find((v) => !used.has(v))
    if (free) {
      used.set(free, item)
      return true
    }
    for (const vehicle of options) {
      const other = used.get(vehicle)
      if (!other || other === item || tried.has(vehicle)) continue
      tried.add(vehicle)
      if (place(other, tried)) {
        used.set(vehicle, item)
        return true
      }
    }
    return false
  }

  const missing: AaoItem[] = []
  for (const item of preset.items) {
    let placed = 0
    while (placed < item.count && place(item, new Set())) placed++
    if (placed < item.count) missing.push({ ...item, count: item.count - placed })
  }
  return { vehicles: [...used.keys()].filter((v) => !there.has(v)), missing }
}

/** Macht aus ausgewählten Fahrzeugen die Einträge einer neuen Vorlage. */
export function itemsFrom(vehicles: Vehicle[], types: ReadonlyMap<number, VehicleType>): AaoItem[] {
  const counts = new Map<string, number>()
  for (const v of vehicles) {
    const key = types.get(v.typeId)?.key
    if (key) counts.set(key, (counts.get(key) ?? 0) + 1)
  }
  // Mehr nimmt der Server je Vorlage nicht an.
  return [...counts].slice(0, 20).map(([key, count]) => ({ kind: 'type', key, count: Math.min(count, 50) }))
}

const roles = (...entries: [string, number][]): AaoItem[] => entries.map(([key, count]) => ({ kind: 'role', key, count }))
const starter = (name: string, color: string, orgs: AaoPreset['orgs'], words: string[], items: AaoItem[]): Omit<AaoPreset, 'id'> =>
  ({ name, color, orgs, words, items, folder: '', fillUp: true, direct: false })

/** Fertige Vorlagen für den Anfang. Jede braucht nur Fahrzeuge, die der Spieler schon hat. */
export const STARTERS: Omit<AaoPreset, 'id'>[] = [
  starter('Kleinbrand', '#c92a2a', ['fire'], ['müll', 'kleinbrand', 'rauchmelder', 'angebrannt'], roles(['LF', 1])),
  starter('Gebäudebrand', '#a51111', ['fire'], ['kellerbrand', 'zimmerbrand', 'dachstuhl', 'küche', 'wohnung'], roles(['LF', 2], ['DLK', 1], ['ELW1', 1])),
  starter('Großbrand', '#7a0c0c', ['fire'], ['großbrand', 'hochhaus', 'lagerhalle'], roles(['LF', 4], ['DLK', 2], ['ELW1', 1], ['RTW', 1])),
  starter('Verkehrsunfall', '#d9730d', ['fire'], ['unfall', 'klemmt'], roles(['LF', 1], ['RW', 1], ['RTW', 1])),
  starter('Technische Hilfe', '#8a5a14', ['fire'], ['baum', 'ölspur', 'wasser im', 'verschlossener tür'], roles(['LF', 1])),
  starter('Rettungsdienst', '#f2c80f', ['ems'], [], roles(['RTW', 1])),
  starter('Notarzt', '#e8a200', ['ems'], ['herz', 'bewusstlos', 'atemnot', 'schwer', 'schlaganfall'], roles(['RTW', 1], ['NEF', 1])),
  starter('Krankentransport', '#b8c1c9', ['ems'], ['krankentransport'], roles(['KTW', 1])),
  starter('Streife', '#2f8f4e', ['police'], [], roles(['FUSTW', 1])),
  starter('Streife doppelt', '#1f6b39', ['police'], ['einbruch', 'überfall', 'schläger', 'flüchtig', 'raub'], roles(['FUSTW', 2])),
  starter('THW Bergung', '#4a5560', ['thw'], [], roles(['GKW', 1], ['MZGW', 1])),
  starter('Wasserrettung', '#3f8c94', ['water'], [], roles(['GWW', 1], ['BOOT', 1])),
  starter('Bergrettung', '#8a5a3c', ['mountain'], [], roles(['BRF', 1])),
  starter('Feldjäger', '#5b6b2f', ['bundeswehr'], ['kaserne', 'militär', 'kolonne'], roles(['FJG', 1])),
  starter('Pionierzug', '#4a5727', ['bundeswehr'], ['hochwasser', 'deich', 'brücke'], roles(['BWPIO', 2], ['BWLKW', 1], ['BWMANN', 1])),
  starter('Sanitätszug', '#3e4a21', ['bundeswehr'], ['verletzte', 'sanität'], roles(['BWARZT', 1], ['BWSAN', 2])),
  starter('Bundespolizei Streife', '#2b6e63', ['federal-police'], [], roles(['BPOL', 1])),
  starter('Bundespolizei Bahn', '#1f554c', ['federal-police'], ['gleis', 'zug', 'bahn'], roles(['BAHNB', 1], ['BPOL', 1])),
  starter('Zollstreife', '#5d6b52', ['customs'], [], roles(['ZOLL', 1])),
  starter('Zollkontrolle', '#48553f', ['customs'], ['kontrolle', 'schmuggel'], roles(['ZOLLK', 1], ['ZHUND', 1])),
  starter('Bombenfund', '#8c4a1a', ['eod'], [], roles(['KMRD', 1], ['KMTRANS', 1])),
  starter('Panne', '#b88a00', ['towing'], ['panne', 'batterie'], roles(['PANNE', 1])),
  starter('Abschleppen', '#8f6b00', ['towing'], [], roles(['ABSCHLEPP', 1])),
  starter('Krisenintervention', '#7a5c86', ['ems'], ['angehörige', 'betreuung'], roles(['PSNV', 1])),
  starter('Betreuungszug', '#5f476a', ['ems'], ['evakuierung', 'notunterkunft', 'räumung'], roles(['BTFUE', 1], ['BTLKW', 1], ['BTMTW', 1])),
]

/** Was der Fuhrpark besetzen kann und was es unter diesem Namen noch nicht gibt. */
export function startersFor(vehicles: Vehicle[], typeOf: (vehicle: Vehicle) => VehicleType | undefined, existing: AaoPreset[]) {
  const owned = new Set(vehicles.flatMap((v) => typeOf(v)?.capabilities.roles ?? []))
  const names = new Set(existing.map((p) => p.name.toLowerCase()))
  return STARTERS.filter((s) => s.items.every((i) => owned.has(i.key)) && !names.has(s.name.toLowerCase()))
}

/** Gruppen in der Reihenfolge der Vorlagen. */
export const foldersOf = (presets: Pick<AaoPreset, 'folder'>[]) => [...new Set(presets.map((p) => p.folder).filter(Boolean))]

/** Schwarze oder weiße Schrift, je nachdem, was auf der Farbe besser lesbar ist. */
export function textOn(color: string): string {
  const channel = (start: number) => {
    const value = parseInt(color.slice(start, start + 2), 16) / 255
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4
  }
  const luminance = 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5)
  return luminance > 0.179 ? '#111' : '#fff'
}
