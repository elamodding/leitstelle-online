import type { BoardTheme, MissionBoard } from './types'

/** Aufgaben der Lagetafel, soweit der Client sie anzeigen muss. Ob etwas gelöst ist, entscheidet der Server. */

const SIDES = [[-1, 0], [0, 1], [1, 0], [0, -1]] as const

function beside(cell: number, side: number, width: number, count: number): number | undefined {
  const [r, c] = [Math.floor(cell / width) + SIDES[side]![0], cell % width + SIDES[side]![1]]
  return r < 0 || c < 0 || c >= width || r * width + c >= count ? undefined : r * width + c
}

/** Offene Seiten eines Schlauchstücks als Bits: oben 1, rechts 2, unten 4, links 8. */
export const turnPipe = (open: number, turns: number) => ((open << turns) | (open >> (4 - turns))) & 15

/** Stücke, bis zu denen das Wasser von links oben kommt. */
export function wetPipes(cells: number[], width: number): Set<number> {
  const wet = new Set<number>()
  const open = cells[0]! & 8 ? [0] : []
  while (open.length) {
    const cell = open.pop()!
    if (wet.has(cell)) continue
    wet.add(cell)
    for (let side = 0; side < 4; side++) {
      const next = beside(cell, side, width, cells.length)
      if (next !== undefined && cells[cell]! & (1 << side) && cells[next]! & (1 << ((side + 2) % 4))) open.push(next)
    }
  }
  return wet
}

/** Am Ende rechts unten kommt Wasser an. */
export const flows = (cells: number[], width: number) => wetPipes(cells, width).has(cells.length - 1) && !!(cells[cells.length - 1]! & 2)

/** Kürzester Weg vom Rand bis zur Gefahrenstelle, der noch offen ist. */
export function openWay(cells: number[], barriers: Set<number>, width: number): number[] {
  const start = cells.indexOf(2)
  const from = new Map<number, number>([[start, -1]])
  const queue = [start]
  for (const cell of queue) {
    const [r, c] = [Math.floor(cell / width), cell % width]
    if (!r || !c || r === width - 1 || c === width - 1) {
      const way: number[] = []
      for (let at = cell; at !== -1; at = from.get(at)!) way.push(at)
      return way
    }
    for (let side = 0; side < 4; side++) {
      const next = beside(cell, side, width, cells.length)
      if (next !== undefined && !from.has(next) && cells[next] !== 1 && !barriers.has(next)) {
        from.set(next, cell)
        queue.push(next)
      }
    }
  }
  return []
}

/** Wo die Abschnitte auf dem Plan liegen, in Prozent, je Art der Einsatzstelle. */
export const ZONES: Record<BoardTheme, [x: number, y: number][]> = {
  MARCH: [[80, 22], [50, 32], [33, 76], [18, 26], [80, 74]],
  VENUE: [[18, 28], [50, 24], [50, 72], [83, 28], [17, 76]],
  FIRE: [[50, 18], [50, 80], [17, 30], [83, 28], [83, 76]],
  MEDICAL: [[20, 26], [50, 46], [81, 26], [20, 78], [81, 78]],
  TECHNICAL: [[50, 40], [21, 24], [80, 24], [22, 78], [79, 78]],
  WATER: [[18, 26], [82, 26], [50, 46], [24, 80], [79, 80]],
  MOUNTAIN: [[30, 18], [54, 46], [19, 58], [40, 84], [82, 74]],
}

export type BoardState = 'calm' | 'full' | 'short'
export const sectionState = (section: MissionBoard['sections'][number]): BoardState =>
  !section.needed ? 'calm' : section.vehicles.length >= section.needed ? 'full' : 'short'

/** Wie gut die Abschnitte bisher besetzt waren, 0 bis 1. Dieselbe Rechnung wie auf dem Server: Zwei Minuten bleiben außen vor. */
export function boardQuality(board: Pick<MissionBoard, 'coveredMs' | 'rate' | 'since' | 'startedAt'>, now: number): number {
  const covered = board.coveredMs + board.rate * Math.max(0, now - new Date(board.since).getTime())
  return Math.min(1, covered / Math.max(60_000, now - new Date(board.startedAt).getTime() - 120_000))
}
