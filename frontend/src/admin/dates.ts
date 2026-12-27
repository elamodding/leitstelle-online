/** Zeitangaben der Admin-Seiten. `datetime-local` rechnet in der Zeitzone des Browsers, die API in UTC. */
import { formatClock, formatDate } from '@/lib/format'

/** So kennzeichnet der Server eine dauerhafte Sperre (`UserService.FOREVER`). */
export const FOREVER = '9999-01-01T00:00:00Z'

export const isForever = (iso: string) => new Date(iso).getUTCFullYear() >= 9999
export const isActive = (iso: string | undefined) => iso !== undefined && new Date(iso).getTime() > Date.now()
/** Mit geschütztem Leerzeichen, damit Datum und Uhrzeit in Tabellen in einer Zeile bleiben. */
export const formatStamp = (iso: string) => `${formatDate(iso)}\u00a0${formatClock(iso)}`
/** Für Tabellenprogramme, die das geschützte Leerzeichen nicht als Datum erkennen. */
export const plainStamp = (iso: string) => `${formatDate(iso)} ${formatClock(iso)}`
export const formatUntil = (iso: string) => (isForever(iso) ? 'dauerhaft' : formatStamp(iso))

/** ISO-Zeitpunkt → Wert für `datetime-local`. */
export function toLocalInput(iso: string | undefined): string {
  if (!iso) return ''
  const date = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** Frühester Wert für ein Ende in der Zukunft. */
export const soonest = () => toLocalInput(new Date(Date.now() + 60_000).toISOString())

/** Wert aus `datetime-local` → ISO-Zeitpunkt. Ein unverändertes Feld behält den genauen alten Wert samt Sekunden. */
export function fromLocalInput(value: string, previous?: string): string | undefined {
  if (!value) return undefined
  return value === toLocalInput(previous) ? previous : new Date(value).toISOString()
}
