/** So viele Wachen zeichnet oder überspringt der Browser in der Liste auf einmal. */
export const BLOCK = 10
/** Ungefähre Höhe einer zugeklappten Wache. */
export const STATION_HEIGHT = 53
const ROW = 29
/** Platz für die Fahrzeuge einer aufgeklappten Wache. Ohne Fahrzeuge steht dort ein Hinweis. */
export const listHeight = (vehicles: number) => Math.max(1, vehicles) * ROW + 12

export function chunks<T>(all: T[], size: number): T[][] {
  const parts: T[][] = []
  for (let i = 0; i < all.length; i += size) parts.push(all.slice(i, i + size))
  return parts
}
