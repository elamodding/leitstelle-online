import type { Building, BuildingExtension, BuildingType, Construction, World } from './types'

/** So viele Bauarbeiten laufen in einem Gebäude höchstens gleichzeitig. */
export const PARALLEL_WORKS = 2

/** Das Gebäude selbst wird noch gebaut. */
export const isUnfinished = (building: Building) => building.constructions.some((c) => c.kind === 'BUILDING')

/** Leitstellengebäude oder Wache mit einer Leitstelle, auch wenn sie noch im Bau ist. */
export const isCenter = (building: Building, type?: BuildingType) => !!type && (type.capacity.controlCenter
  || type.extensions.some((e) => e.controlCenter && (building.extensions.includes(e.key) || building.constructions.some((c) => c.key === e.key))))

export function workName(construction: Construction, building: Building, type?: BuildingType): string {
  if (construction.kind === 'BUILDING') return 'Neubau'
  if (construction.kind === 'LEVEL') return `Ausbaustufe ${building.level + 1}`
  return type?.extensions.find((e) => e.key === construction.key)?.name ?? 'Erweiterung'
}

/** Restzeit in Sekunden, nie negativ. */
export const remaining = (construction: Construction, now: number) =>
  Math.max(0, Math.ceil((new Date(construction.endsAt).getTime() - now) / 1000))

export function progress(construction: Construction, now: number): number {
  const start = new Date(construction.startedAt).getTime()
  const total = new Date(construction.endsAt).getTime() - start
  return total > 0 ? Math.min(1, Math.max(0, (now - start) / total)) : 1
}

/** Preis fürs Überspringen. Berechnet wird jede angefangene Minute, abgerechnet nach der Uhr des Servers. */
export const skipPrice = (construction: Construction, now: number, perMinute: number) =>
  Math.ceil(remaining(construction, now) / 60) * perMinute

/**
 * Warum sich eine Erweiterung noch nicht bauen lässt.
 *
 * @param all alle Gebäude, die der Spieler sieht
 * @param types ihre Gebäudetypen
 */
export function blocked(extension: BuildingExtension, building: Building, type: BuildingType, all: Iterable<Building> = [], types: ReadonlyMap<number, BuildingType> = new Map()): string | undefined {
  if (building.allianceId && (extension.controlCenter || extension.slots || extension.bays.length || extension.countsAs)) return 'Nur in eigenen Gebäuden'
  if (extension.controlCenter) {
    if (building.volunteer) return 'Nur mit hauptamtlicher Besetzung'
    const center = [...all].find((b) => !b.allianceId && b.id !== building.id && isCenter(b, types.get(b.typeId)))
    if (center) return `Du hast schon eine Leitstelle: ${center.name}`
  }
  const missing = extension.requires.filter((key) => !building.extensions.includes(key))
    .map((key) => type.extensions.find((e) => e.key === key)?.name ?? key)
  if (missing.length) return `Zuerst nötig: ${missing.join(' und ')}`
  if (building.beds < extension.minBeds) return `Erst ab ${extension.minBeds} Betten`
  if (extension.perBuildings) {
    const same = [...all].filter((b) => b.typeId === building.typeId && b.allianceId === building.allianceId)
    const finished = same.filter((b) => !isUnfinished(b)).length
    const used = same.filter((b) => b.extensions.includes(extension.key) || b.constructions.some((c) => c.key === extension.key)).length
    if (used >= Math.floor(finished / extension.perBuildings)) {
      return `Eines je ${extension.perBuildings} fertige Gebäude dieser Art. Du hast ${finished}, ausgebaut: ${used}`
    }
  }
  return undefined
}

/**
 * Umkreis in Metern, in dem die Einsätze einer Wache liegen, 0 ohne eigene Einsätze.
 *
 * @param building ein vorhandenes Gebäude mit seinen Erweiterungen, auch ein Krankenhaus mit Rettungswache
 */
export function missionRadius(type: BuildingType | undefined, building: Building | undefined, limits: Pick<World['limits'], 'missionRadius' | 'terrainRadius'>): number {
  if (!type || (!type.baseSlots && !(building?.slots && !building.allianceId))) return 0
  const extra = type.extensions.reduce((sum, e) => sum + (building?.extensions.includes(e.key) ? (e.extraRadius ?? 0) : 0), 0)
  return (type.capacity.terrain ? limits.terrainRadius : limits.missionRadius) + extra
}
