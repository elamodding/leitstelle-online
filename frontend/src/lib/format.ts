const number = new Intl.NumberFormat('de-DE')
const relative = new Intl.RelativeTimeFormat('de-DE', { numeric: 'auto' })
const clock = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', hour: '2-digit', minute: '2-digit' })
const dateTime = new Intl.DateTimeFormat('de-DE', {
  timeZone: 'Europe/Berlin',
  day: '2-digit',
  month: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
})

export const formatNumber = (value: number) => number.format(value)
/** 3000 → „3 km“, 2500 → „2,5 km“ */
export const formatKm = (meters: number) => `${number.format(Math.round(meters / 100) / 10)} km`
export const formatClock = (iso: string) => clock.format(new Date(iso))
export const formatDateTime = (iso: string) => dateTime.format(new Date(iso))

/** 214 → „3:34“ */
export function formatMinutes(seconds: number): string {
  const total = Math.round(seconds)
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`
}

/** 214 → „03 Min. 34 Sek.“ */
export function formatDuration(seconds: number): string {
  const total = Math.max(0, Math.round(seconds))
  // Ab einem Tag reichen Tage und Stunden.
  if (total >= 86_400) return formatSpan(total - (total % 3600))
  const pad = (n: number) => String(n).padStart(2, '0')
  const hours = Math.floor(total / 3600)
  const rest = `${pad(Math.floor((total % 3600) / 60))} Min. ${pad(total % 60)} Sek.`
  return hours > 0 ? `${hours} Std. ${rest}` : rest
}

/** Fahrzeit in Listen. Ab einer Stunde kommt es auf Sekunden nicht mehr an: 5675 → „1 Std. 35 Min.“ */
export const formatWay = (seconds: number) => (seconds < 3600 ? formatDuration(seconds) : formatSpan(Math.round(seconds / 60) * 60))

/** Feste Dauer ohne überflüssige Nullen, z. B. „1 Std. 30 Min.“ oder „sofort“. */
export function formatSpan(seconds: number): string {
  const total = Math.max(0, Math.round(seconds))
  const days = Math.floor(total / 86_400)
  const parts = [[days, days === 1 ? 'Tag' : 'Tage'], [Math.floor((total % 86_400) / 3600), 'Std.'], [Math.floor((total % 3600) / 60), 'Min.'], [total % 60, 'Sek.']] as const
  return parts.filter(([n]) => n).map(([n, unit]) => `${n} ${unit}`).join(' ') || 'sofort'
}

export function formatRelative(iso: string, now: number): string {
  const seconds = Math.round((new Date(iso).getTime() - now) / 1000)
  const abs = Math.abs(seconds)
  if (abs < 45) return 'gerade eben'
  if (abs < 3600) return relative.format(Math.round(seconds / 60), 'minute')
  if (abs < 86_400) return relative.format(Math.round(seconds / 3600), 'hour')
  return relative.format(Math.round(seconds / 86_400), 'day')
}

const dayMonth = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', day: '2-digit', month: '2-digit' })
const dayKey = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Berlin' })

/** „vor einem Tag (gestern um 11:27 Uhr)“, Kalendertage nach deutscher Zeit. */
export function formatMoment(iso: string, now: number): string {
  const date = new Date(iso)
  const days = Math.round((Date.parse(dayKey.format(now)) - Date.parse(dayKey.format(date))) / 86_400_000)
  const day = days === 0 ? 'heute' : days === 1 ? 'gestern' : `am ${dayMonth.format(date)}`
  // Ganze Tage ausschreiben, sonst stünde dort „gestern (gestern um …)“.
  const age = Math.round((now - date.getTime()) / 86_400_000)
  const ago = now - date.getTime() < 86_370_000 ? formatRelative(iso, now) : age === 1 ? 'vor einem Tag' : `vor ${age} Tagen`
  return `${ago} (${day} um ${clock.format(date)} Uhr)`
}

const date = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', day: '2-digit', month: '2-digit', year: 'numeric' })
export const formatDate = (iso: string) => date.format(new Date(iso))

/** Höchstens eine Nachkommastelle, z. B. „2,5“. */
export const formatFactor = (n: number) => n.toLocaleString('de-DE', { maximumFractionDigits: 1 })
