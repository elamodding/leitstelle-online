import type { Position } from '../types'

/** `area`: hier entstehen Einsätze. `region`: Spieler mit einer Wache hier bekommen sie. */
export type Drawing = 'point' | 'area' | 'region'

export interface Shapes {
  point?: Position
  area: Position[]
  region: Position[]
}
