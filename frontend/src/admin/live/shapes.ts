import type { Position } from '../types'

/** `area`: hier entstehen Einsätze. `region`: Spieler mit einer Wache hier bekommen sie. `staging`: Bereitstellungsraum. */
export type Drawing = 'point' | 'staging' | 'area' | 'region'

export interface Shapes {
  point?: Position
  /** Globaler Bereitstellungsraum. */
  staging?: Position
  area: Position[]
  region: Position[]
}
