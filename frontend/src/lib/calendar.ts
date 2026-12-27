/** Tag als Schlüssel in der Zeit des Geräts, zum Beispiel „2026-12-24“. */
export const dayKey = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`

/** Alle Tage eines Monatsblatts von Montag bis Sonntag, mit den Rändern der Nachbarmonate. */
export function monthDays(year: number, month: number): Date[] {
  const first = new Date(year, month, 1)
  const before = (first.getDay() + 6) % 7
  const length = new Date(year, month + 1, 0).getDate()
  return Array.from({ length: Math.ceil((before + length) / 7) * 7 }, (_, i) => new Date(year, month, 1 - before + i))
}
/** Wert für ein Feld vom Typ „datetime-local“. */
export const localInput = (date: Date) => `${dayKey(date)}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
