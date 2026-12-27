import type { MissionContent } from '@/admin/types'
import type { Org, OwnMission } from './types'

/** Anfang für einen neuen Einsatz. Was fehlt, sagt das Spiel nach dem Speichern. */
export const emptyMission = (org: Org): MissionContent => ({
  keyword: '', org, description: '', requirements: [], durationSeconds: 300, credits: 0, unlock: {}, locationTypes: ['ADDRESS'], weight: 15,
})

const NUMBERS = ['amount', 'min', 'max', 'durationSeconds', 'treatmentSeconds', 'afterSeconds', 'credits', 'weight']

/** Leere Zahlenfelder liefern Text statt einer Zahl. `count` ist im Notruf ein Text, in den Anforderungen eine Zahl. */
export function cleanDraft(data: MissionContent): MissionContent {
  return JSON.parse(JSON.stringify(data), function (this: Record<string, unknown>, key: string, value: unknown) {
    return value === '' && (NUMBERS.includes(key) || (key === 'count' && 'type' in this)) ? 0 : value
  }) as MissionContent
}

/** Zum Vergleich, ob es etwas zu speichern gibt. */
export const sameDraft = (a: MissionContent, b: MissionContent) => JSON.stringify(a) === JSON.stringify(b)

/** Bevorzugt eine Wache der Organisation, sonst irgendeine. */
export function firstStation<T extends { id: number }>(stations: T[], org: Org, orgOf: (station: T) => Org | undefined): number | undefined {
  return (stations.find((s) => orgOf(s) === org) ?? stations[0])?.id
}

/** Wie es um einen eigenen Einsatz steht. */
export function stateOfMission(m: OwnMission): string {
  const parts = []
  if (m.inGame) parts.push('Im Spiel für alle')
  if (m.published) parts.push(m.users === 1 ? 'In der Galerie, 1-mal übernommen' : `In der Galerie, ${m.users}-mal übernommen`)
  if (m.submission === 'PENDING') parts.push(m.published ? 'Neue Fassung wird geprüft' : 'Wird vom Team geprüft')
  if (m.submission === 'REJECTED') parts.push(`Nicht freigegeben: ${m.reason ?? ''}`)
  if (!parts.length) parts.push(m.problem ? `Entwurf. ${m.problem}` : 'Fertig, noch nicht eingereicht')
  return parts.join(' · ')
}
