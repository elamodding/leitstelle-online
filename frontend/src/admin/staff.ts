import type { StaffRole } from './types'

/** Teamränge von oben nach unten, je Bereich eine Gruppe. */
export function byArea(ranks: StaffRole[]): { name: string; ranks: StaffRole[] }[] {
  const result: { name: string; ranks: StaffRole[] }[] = []
  for (const rank of [...ranks].reverse()) {
    const last = result[result.length - 1]
    if (last?.name === rank.area) last.ranks.push(rank)
    else result.push({ name: rank.area, ranks: [rank] })
  }
  return result
}
