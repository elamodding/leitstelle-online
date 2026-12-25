import type { PlayerRank, StaffRank } from './types'

/** Rang zu einer Punktzahl. Die Liste ist vom niedrigsten zum höchsten sortiert. */
export function rankAt(ranks: PlayerRank[], points: number): PlayerRank | undefined {
  return ranks.findLast((r) => r.points <= points)
}

export function nextRank(ranks: PlayerRank[], points: number): PlayerRank | undefined {
  return ranks.find((r) => r.points > points)
}

/** Fortschritt zum nächsten Rang von 0 bis 1, auf dem höchsten Rang 1. */
export function rankProgress(ranks: PlayerRank[], points: number): number {
  const next = nextRank(ranks, points)
  if (!next) return 1
  const from = rankAt(ranks, points)?.points ?? 0
  return Math.min(1, Math.max(0, (points - from) / (next.points - from)))
}

export const staffRank = (ranks: StaffRank[], role?: string) => ranks.find((r) => r.role === role)

/** Schwarz oder Weiß, was auf dieser Farbe besser lesbar ist. */
export function inkOn(color: string): '#000' | '#fff' {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const part = parseInt(color.slice(i, i + 2), 16) / 255
    return part <= 0.04045 ? part / 12.92 : ((part + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * (r ?? 0) + 0.7152 * (g ?? 0) + 0.0722 * (b ?? 0) > 0.179 ? '#000' : '#fff'
}
