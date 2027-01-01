import { formatNumber, formatSpan } from './format'
import type { MissionRecordDetail, RecordUnit } from './types'

export type StepKind = 'call' | 'alarm' | 'depart' | 'arrive' | 'work' | 'report' | 'leave' | 'end'
export interface Step {
  at: string
  kind: StepKind
  title: string
  text?: string
}

const ms = (iso: string) => new Date(iso).getTime()
const unitName = (u: RecordUnit) => (u.owner ? `${u.callsign} (${u.owner})` : u.callsign)

/** Abstand zum Eingang des Einsatzes: „+3:34“, ab einer Stunde „+1:03:34“. */
export function offset(from: string, at: string): string {
  const total = Math.max(0, Math.round((ms(at) - ms(from)) / 1000))
  const pad = (n: number) => String(n).padStart(2, '0')
  const [h, m, s] = [Math.floor(total / 3600), Math.floor((total % 3600) / 60), total % 60]
  return h ? `+${h}:${pad(m)}:${pad(s)}` : `+${m}:${pad(s)}`
}

/** Sekunden vom Eingang bis zum ersten Fahrzeug und ob das rechtzeitig war. */
export function response(detail: MissionRecordDetail): { seconds: number; inTime: boolean } | undefined {
  const { createdAt, firstArrivalAt } = detail.mission
  if (!firstArrivalAt) return undefined
  const seconds = Math.max(0, Math.round((ms(firstArrivalAt) - ms(createdAt)) / 1000))
  return { seconds, inTime: seconds <= detail.limitMinutes * 60 }
}

/** Fahrzeuge mit demselben Zeitpunkt stehen zusammen, damit ein Löschzug nicht zehn Zeilen füllt. */
function together(units: RecordUnit[], time: (u: RecordUnit) => string | undefined, kind: StepKind, title: string): Step[] {
  const groups = new Map<number, RecordUnit[]>()
  for (const u of units) {
    const at = time(u)
    if (!at) continue
    const second = Math.floor(ms(at) / 1000)
    groups.set(second, [...(groups.get(second) ?? []), u])
  }
  return [...groups.values()].map((list) => ({ at: time(list[0]!)!, kind, title, text: list.map(unitName).join(', ') }))
}

const ORDER: StepKind[] = ['call', 'alarm', 'depart', 'arrive', 'work', 'report', 'leave', 'end']

/** Ablauf des Einsatzes vom Eingang bis zum Ende, älteste zuerst. */
export function timeline(detail: MissionRecordDetail): Step[] {
  const { mission, units } = detail
  const steps: Step[] = [
    { at: mission.createdAt, kind: 'call', title: 'Einsatz eingegangen', text: mission.address },
    ...together(units, (u) => u.alarmedAt, 'alarm', 'Alarmiert'),
    ...together(units, (u) => u.departedAt, 'depart', 'Ausgerückt'),
    ...together(units, (u) => u.arrivedAt, 'arrive', 'Eingetroffen'),
    ...detail.reports.map((r): Step => ({ at: r.createdAt, kind: 'report', title: r.author ? `Rückmeldung von ${r.author}` : 'Lagemeldung', text: r.text })),
    // Wer bis zum Ende blieb, steht nicht noch einmal einzeln da.
    ...together(units.filter((u) => u.arrivedAt && u.releasedAt && ms(u.releasedAt) < ms(mission.finishedAt) - 1000 && !u.transported), (u) => u.releasedAt, 'leave', 'Wieder frei'),
    ...together(units.filter((u) => u.transported), (u) => u.releasedAt, 'leave', 'Abfahrt mit Patient oder Gefangenem'),
    { at: mission.finishedAt, kind: 'end', title: mission.success ? 'Einsatz abgeschlossen' : 'Einsatz ohne Erfolg beendet', text: mission.credits > 0 ? `${formatNumber(mission.credits)} Credits verdient` : undefined },
  ]
  if (detail.startedAt) steps.push({ at: detail.startedAt, kind: 'work', title: 'Alle nötigen Kräfte vor Ort, die Arbeit beginnt' })
  return steps.sort((a, b) => Math.floor(ms(a.at) / 1000) - Math.floor(ms(b.at) / 1000) || ORDER.indexOf(a.kind) - ORDER.indexOf(b.kind))
}

/** Dauer in Worten, bei fehlender Angabe ein Strich. */
export const between = (from?: string, to?: string) => (from && to ? formatSpan(Math.max(0, Math.round((ms(to) - ms(from)) / 1000))) : '–')
