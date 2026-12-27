import type { BuildingType, EquipmentType, Org, VehicleType } from './types'

export type BuildSection = Org | 'control' | 'alliance'
export interface BuildGroup { key: BuildSection; title: string; alliance: boolean; types: BuildingType[] }

/** Warum ein Gebäude gerade nicht gebaut werden kann, leer = es geht. Ob das Geld reicht, steht getrennt am Preis. */
export function blockedBy(type: BuildingType, ownTypes: { typeId: number; finished: boolean }[], types: BuildingType[]): string {
  const { minBuildings, firstStation, maxPerPlayer, needs } = type.capacity
  if (maxPerPlayer > 0 && ownTypes.filter((b) => b.typeId === type.id).length >= maxPerPlayer) return 'Schon gebaut'
  const finished = ownTypes.filter((b) => b.finished)
  if (finished.length < minBuildings && !(firstStation && !ownTypes.length)) return `Ab ${minBuildings} fertigen Gebäuden, du hast ${finished.length}`
  const needed = needs ? types.find((t) => t.key === needs) : undefined
  return needs && !finished.some((b) => b.typeId === needed?.id) ? `Braucht zuerst: ${needed?.name ?? needs}` : ''
}

export const vehiclesFor = (type: BuildingType, vehicles: VehicleType[]) => vehicles.filter((v) => v.active && v.allowedBuildings.includes(type.key))

const normal = (text: string) => text.toLowerCase().replace(/ß/g, 'ss')
/**
 * Sucht im Namen des Gebäudes, in seiner Organisation, seinen Fahrzeugen, seiner Ausrüstung und seinen Erweiterungen.
 *
 * @returns wodurch es passt: '' = schon am Namen, sonst der Name des Treffers. `undefined` = passt nicht
 */
export function matchOf(type: BuildingType, orgName: string, text: string, vehicles: VehicleType[], equipment: EquipmentType[]): string | undefined {
  const words = normal(text).split(/\s+/).filter(Boolean)
  const has = (...parts: string[]) => words.every((w) => parts.some((p) => normal(p).includes(w)))
  if (has(type.name, orgName)) return ''
  const goods = [...vehiclesFor(type, vehicles), ...equipment.filter((e) => e.active && e.allowedBuildings.includes(type.key))]
  return (goods.find((g) => has(g.name, g.shortName, type.name, orgName)) ?? type.extensions.find((e) => has(e.name, type.name, orgName)))?.name
}
