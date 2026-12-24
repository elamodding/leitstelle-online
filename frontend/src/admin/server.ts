import { formatNumber } from '@/lib/format'
import { formatStamp } from './dates'
import type { ServerFacts, SystemOverview } from './types'

const TASKS: Record<string, string> = {
  backup: 'Backup', restore: 'Wiederherstellung', reset: 'Hard-Reset', routing: 'Neuimport der Straßendaten',
  restart: 'Neustart', update: 'Update', setup: 'Neueinrichtung des Servers', memory: 'Änderung des Arbeitsspeichers',
}

/** Stand der laufenden oder letzten Serveraufgabe in einem Satz. */
export function taskReport(tasks: SystemOverview['tasks']): string {
  const s = tasks.status
  if (tasks.waiting) return 'Ein Auftrag wartet auf seinen Start.'
  if (!s?.state || !s.task) return ''
  const name = TASKS[s.task] ?? s.task
  if (s.state === 'RUNNING' && !tasks.busy) return `${name}: abgebrochen, der Server hat kein Ende gemeldet.`
  if (s.state === 'RUNNING') return `${name} läuft${s.startedAt ? ` seit ${formatStamp(s.startedAt)}` : ''} …`
  return `${name} ${s.state === 'DONE' ? 'abgeschlossen' : 'fehlgeschlagen'}${s.finishedAt ? ` am ${formatStamp(s.finishedAt)}` : ''}${s.message ? `: ${s.message}` : ''}`
}

/** Unter dieser Adresse ist das Spiel nach der Einrichtung erreichbar, soweit das von hier aus bekannt ist. */
export function serverAddress(domain: string, port: number, tls: boolean): string {
  if (domain) return `${tls || port !== 80 ? 'https' : 'http'}://${domain}`
  return `http://<IP-Adresse>${port === 80 ? '' : `:${port}`}`
}

/** Gebiete von Geofabrik, die sich als Straßennetz anbieten. */
export const REGIONS: { url: string; label: string }[] = [
  { url: 'https://download.geofabrik.de/europe/germany-latest.osm.pbf', label: 'Ganz Deutschland (ab 16 GB RAM)' },
  ...Object.entries({
    'baden-wuerttemberg': 'Baden-Württemberg', bayern: 'Bayern', berlin: 'Berlin', brandenburg: 'Brandenburg mit Berlin',
    bremen: 'Bremen', hamburg: 'Hamburg', hessen: 'Hessen', 'mecklenburg-vorpommern': 'Mecklenburg-Vorpommern',
    niedersachsen: 'Niedersachsen mit Bremen', 'nordrhein-westfalen': 'Nordrhein-Westfalen', 'rheinland-pfalz': 'Rheinland-Pfalz',
    saarland: 'Saarland', sachsen: 'Sachsen', 'sachsen-anhalt': 'Sachsen-Anhalt', 'schleswig-holstein': 'Schleswig-Holstein',
    thueringen: 'Thüringen',
  }).map(([key, label]) => ({ url: `https://download.geofabrik.de/europe/germany/${key}-latest.osm.pbf`, label })),
]

export const regionLabel = (url: string) => REGIONS.find((r) => r.url === url)?.label ?? url

/** „4g“ aus der Konfiguration in GB, Angaben in MB gerundet. */
export function heapGb(text: string): number {
  const match = /^(\d+)([gm])$/i.exec(text)
  if (!match) return 1
  const value = Number(match[1])
  return match[2]!.toLowerCase() === 'g' ? value : Math.max(1, Math.round(value / 1024))
}

const SERVICES: Record<string, string> = {
  'leitstelle-live': 'Spiel', 'leitstelle-live-routing': 'Routing', postgresql: 'Datenbank', 'redis-server': 'Redis', nginx: 'Webserver',
}
const STATES: Record<string, string> = {
  active: 'läuft', activating: 'startet', deactivating: 'stoppt', inactive: 'gestoppt', failed: 'gestört', reloading: 'lädt neu',
}
export const serviceRows = (facts: ServerFacts) => Object.entries(facts.services)
  .map(([key, state]) => ({ key, label: SERVICES[key] ?? key, state: STATES[state] ?? state, good: state === 'active' }))

/** Byte in GB mit einer Nachkommastelle. */
export const gigabytes = (bytes: number) => formatNumber(Math.round((bytes / 2 ** 30) * 10) / 10)
/** Kleines in MB, Großes in GB. */
export const size = (bytes: number) => (bytes < 2 ** 30 ? `${formatNumber(Math.round(bytes / 2 ** 20))} MB` : `${gigabytes(bytes)} GB`)

export const memoryRows = (facts: ServerFacts) => Object.entries(facts.memory ?? {})
  .map(([key, bytes]) => ({ key, label: SERVICES[key] ?? key, bytes })).sort((a, b) => b.bytes - a.bytes)

/** Aufteilung wie bei der Installation. */
export function memoryAdvice(ramGb: number): { app: number; routing: number } {
  if (ramGb >= 15) return { app: 4, routing: 6 }
  return ramGb >= 8 ? { app: 2, routing: 3 } : { app: 1, routing: 2 }
}
