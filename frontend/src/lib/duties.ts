const dayKey = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Berlin', dateStyle: 'short' })
const weekday = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', weekday: 'long', day: 'numeric', month: 'long' })

/** Tag eines Dienstes: „heute“, „morgen“ oder „Donnerstag, 7. Januar“. */
export function dutyDay(iso: string, now: number): string {
  const days = Math.round((Date.parse(dayKey.format(new Date(iso))) - Date.parse(dayKey.format(now))) / 86_400_000)
  return days === 0 ? 'heute' : days === 1 ? 'morgen' : weekday.format(new Date(iso))
}

/** Ausrückzeit, z. B. „10 bis 25 Sekunden“. */
export const secondsText = (min: number, max: number) =>
  max <= 0 ? 'sofort' : min >= max ? `${min} Sekunden` : `${min} bis ${max} Sekunden`
