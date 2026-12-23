import type { Org, Terrain } from './types'

export const ORG_NAMES: Record<Org, string> = {
  fire: 'Feuerwehr',
  ems: 'Rettungsdienst',
  police: 'Polizei',
  thw: 'Katastrophenschutz',
  water: 'Wasserrettung',
  mountain: 'Bergrettung',
  sea: 'Seenotrettung',
}

/** Wo ein Gebäude stehen darf, das Gelände braucht. */
export const TERRAIN_HINTS: Record<Terrain, string> = {
  WATER: 'höchstens 10 km von einem See, Fluss oder Kanal entfernt',
  MOUNTAIN: 'höchstens 10 km von Bergen (ab 400 m Höhe) oder Felsen entfernt',
  COAST: 'höchstens 10 km von der Nord- oder Ostseeküste entfernt',
}
