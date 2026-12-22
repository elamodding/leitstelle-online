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
export const formatClock = (iso: string) => clock.format(new Date(iso))
export const formatDateTime = (iso: string) => dateTime.format(new Date(iso))

/** 214 → „03 Min. 34 Sek.“ */
export function formatDuration(seconds: number): string {
  const total = Math.max(0, Math.round(seconds))
  const pad = (n: number) => String(n).padStart(2, '0')
  const hours = Math.floor(total / 3600)
  const rest = `${pad(Math.floor((total % 3600) / 60))} Min. ${pad(total % 60)} Sek.`
  return hours > 0 ? `${hours} Std. ${rest}` : rest
}

export function formatRelative(iso: string, now: number): string {
  const seconds = Math.round((new Date(iso).getTime() - now) / 1000)
  const abs = Math.abs(seconds)
  if (abs < 45) return 'gerade eben'
  if (abs < 3600) return relative.format(Math.round(seconds / 60), 'minute')
  if (abs < 86_400) return relative.format(Math.round(seconds / 3600), 'hour')
  return relative.format(Math.round(seconds / 86_400), 'day')
}
