import type { Coverage } from './types'

/** Von schnell (dunkel) nach langsam (hell), ein Farbton. */
export const COVERAGE_COLORS = ['#08306b', '#1c6cb4', '#5ba3d9', '#b3d4ee'] as const

/** Farbstufe einer Fahrzeit: vier gleich lange Abschnitte bis zur gewählten Grenze. */
export const bandOf = (seconds: number, minutes: number) =>
  Math.min(COVERAGE_COLORS.length - 1, Math.floor((seconds / (minutes * 60)) * COVERAGE_COLORS.length))

const clock = (seconds: number) => `${Math.floor(seconds / 60)}:${String(Math.round(seconds % 60)).padStart(2, '0')}`

/** Beschriftung der Farbstufen, z. B. „bis 3:00 min“. */
export const bandLabels = (minutes: number) =>
  COVERAGE_COLORS.map((color, i) => ({ color, label: `bis ${clock(((i + 1) * minutes * 60) / COVERAGE_COLORS.length)} min` }))

export const TILE = 128

export interface CoverageTile {
  /** Linke obere Zelle. */
  x: number
  y: number
  /** Je Zelle Spalte und Zeile in der Kachel und die Fahrzeit. */
  cells: [number, number, number][]
}

/** Teilt die Zellen in Kacheln, damit weit verstreute Wachen kein riesiges Bild ergeben. */
export function tilesOf(coverage: Coverage): CoverageTile[] {
  const tiles = new Map<string, CoverageTile>()
  for (let i = 0; i + 2 < coverage.cells.length; i += 3) {
    const [x, y, seconds] = coverage.cells.slice(i, i + 3) as [number, number, number]
    const left = Math.floor(x / TILE) * TILE
    const top = Math.floor(y / TILE) * TILE
    const key = `${left}/${top}`
    let tile = tiles.get(key)
    if (!tile) tiles.set(key, (tile = { x: left, y: top, cells: [] }))
    tile.cells.push([x - left, y - top, seconds])
  }
  return [...tiles.values()]
}

/** Linke obere Ecke einer Zelle als [Breite, Länge]. */
export function cornerOf(x: number, y: number, zoom: number): [number, number] {
  const size = 2 ** zoom
  return [(Math.atan(Math.sinh(Math.PI * (1 - (2 * y) / size))) * 180) / Math.PI, (x / size) * 360 - 180]
}
