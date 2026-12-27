import { formatNumber, formatSpan } from '@/lib/format'

export type Unit = 'NUMBER' | 'CREDITS' | 'PERCENT' | 'MINUTES' | 'SECONDS' | 'MILLIS' | 'GIGABYTES' | 'DECIMAL'

export interface Figure {
  label: string
  /** Fehlt, wenn es nichts zu messen gab. */
  value?: number
  before?: number
  unit: Unit
  /** Ob mehr davon gut oder schlecht ist. */
  trend: 'GOOD' | 'BAD' | 'NEUTRAL'
  note?: string
}
export interface Series { name: string; values: (number | null)[] }
export interface Chart {
  title: string
  hint?: string
  kind: 'LINE' | 'BARS' | 'STACK' | 'RANK' | 'GRID'
  unit: Unit
  labels: string[]
  /** Ausführliche Beschriftung, leer wenn die kurze genügt. */
  names: string[]
  series: Series[]
}
export interface Column { label: string; type: Unit | 'TEXT' | 'ORG' | 'MONEY' | 'STAMP' | 'PLAYER' | 'ALLIANCE' }
export type Cell = string | number | { id: number; name: string } | null
export interface ReportTable { title: string; hint?: string; columns: Column[]; rows: Cell[][] }
export interface Report { at: string; figures: Figure[]; charts: Chart[]; tables: ReportTable[] }
export interface InsightChoices { topics: { key: string; label: string }[]; days: number[] }

const one = new Intl.NumberFormat('de-DE', { maximumFractionDigits: 1 })

export function formatUnit(value: number | null | undefined, unit: Unit): string {
  if (value === null || value === undefined) return '–'
  switch (unit) {
    case 'PERCENT': return `${one.format(value)} %`
    case 'MINUTES': return value >= 600 ? `${formatNumber(Math.round(value / 60))} Std.` : value ? formatSpan(Math.round(value) * 60) : '0 Min.'
    case 'SECONDS': return value >= 86_400 * 2 ? `${formatNumber(Math.round(value / 86_400))} Tage` : value ? formatSpan(value >= 600 ? Math.round(value / 60) * 60 : value) : '0 Sek.'
    case 'MILLIS': return `${formatNumber(Math.round(value))} ms`
    case 'GIGABYTES': return `${new Intl.NumberFormat('de-DE', { maximumFractionDigits: value < 10 ? 2 : 1 }).format(value)} GB`
    case 'DECIMAL': return one.format(value)
    default: return formatNumber(Math.round(value))
  }
}

/** Einheit hinter den Zahlen der Achse. */
export const axisUnit = (unit: Unit) =>
  ({ NUMBER: '', CREDITS: 'Credits', PERCENT: '%', MINUTES: 'Minuten', SECONDS: 'Sekunden', MILLIS: 'Millisekunden', GIGABYTES: 'GB', DECIMAL: '' })[unit]

/** Veränderung gegenüber dem Zeitraum davor. Ohne Vergleichswert `undefined`. */
export function change(figure: Figure): { text: string; tone: 'good' | 'bad' | 'even'; up: boolean } | undefined {
  const { value, before, unit, trend } = figure
  if (value === undefined || before === undefined || value === null || before === null) return undefined
  const difference = value - before
  // Prozentwerte lassen sich nur in Punkten vergleichen, und von null aus gibt es keinen Anteil.
  const text = unit === 'PERCENT' ? `${one.format(Math.abs(difference))} Punkte`
    : before === 0 ? (difference ? 'vorher keine' : 'unverändert')
      : `${one.format(Math.abs(difference / before) * 100)} %`
  const same = Math.abs(difference) < 0.005
  return {
    text: same ? 'unverändert' : text, up: difference > 0,
    tone: same || trend === 'NEUTRAL' ? 'even' : (difference > 0) === (trend === 'GOOD') ? 'good' : 'bad',
  }
}

export const cellText = (cell: Cell | undefined): string =>
  cell === null || cell === undefined ? '' : typeof cell === 'object' ? cell.name : String(cell)

/** Tabelle als CSV mit Semikolon und Komma als Dezimalzeichen, so öffnet ein deutsches Excel sie richtig. */
export function csv(head: string[], rows: (string | number | null | undefined)[][]): string {
  const cell = (value: string | number | null | undefined) => {
    if (value === null || value === undefined) return ''
    if (typeof value === 'number') return String(value).replace('.', ',')
    // Texte von Spielern dürfen in der Tabellenkalkulation nicht als Formel zählen.
    const safe = /^[=+\-@\t\r]/.test(value) ? `'${value}` : value
    return /[";\n\r]/.test(safe) ? `"${safe.replaceAll('"', '""')}"` : safe
  }
  return `\uFEFF${[head, ...rows].map((row) => row.map(cell).join(';')).join('\r\n')}`
}

export const chartCsv = (chart: Chart) => csv(chart.kind === 'GRID' ? ['Wochentag', ...chart.labels.map((h) => `${h} Uhr`)] : ['', ...chart.series.map((s) => s.name)],
  chart.kind === 'GRID' ? chart.series.map((s) => [s.name, ...s.values])
    : chart.labels.map((label, i) => [chart.names[i] ?? label, ...chart.series.map((s) => s.values[i])]))

export const tableCsv = (table: ReportTable) => csv(table.columns.map((c) => c.label), table.rows.map((row) => row.map((cell) => (typeof cell === 'number' ? cell : cellText(cell)))))

export function download(name: string, text: string) {
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }))
  link.download = `${name.toLowerCase().replace(/[^a-zäöüß0-9]+/g, '-').replace(/^-|-$/g, '')}.csv`
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 10_000)
}

/** Reihenfolge der Farben geprüft: benachbarte bleiben auch bei Farbenblindheit unterscheidbar. „Übrige“ ist immer grau. */
const COLORS = ['#d9484f', '#8c6fd1', '#7f9430', '#d55c9c', '#c98500', '#199e8a']
export const colorOf = (series: Series[], index: number) =>
  series.length === 1 ? '#b3aea4' : series[index]!.name === 'Übrige' ? '#85827c' : COLORS[index % COLORS.length]!
