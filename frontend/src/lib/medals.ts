import type { MedalMetal, MedalMetric, MedalProgress, MedalShape } from './types'

export const METAL: Record<MedalMetal, { name: string; light: string; dark: string }> = {
  BRONZE: { name: 'Bronze', light: '#d99a5b', dark: '#7d4a1f' },
  SILVER: { name: 'Silber', light: '#e3e6ea', dark: '#808890' },
  GOLD: { name: 'Gold', light: '#ffdc73', dark: '#a87900' },
  PLATINUM: { name: 'Platin', light: '#ffffff', dark: '#5f7470' },
}
export const SHAPE: Record<MedalShape, { name: string; path: string }> = {
  CROSS: { name: 'Kreuz', path: 'M24 26h16l-3 11 11-3v16l-11-3 3 11H24l3-11-11 3V34l11 3z' },
  STAR: { name: 'Stern', path: 'M32 23l5.6 11.6 12.8 1.7-9.3 8.9 2.3 12.7L32 51.8l-11.4 6.1 2.3-12.7-9.3-8.9 12.8-1.7z' },
  SHIELD: { name: 'Schild', path: 'M17 27l15-4 15 4v13c0 9-6 15-15 19-9-4-15-10-15-19z' },
  ROUND: { name: 'Rund', path: 'M32 24a18 18 0 1 0 0 36 18 18 0 1 0 0-36z' },
}
/** Für die Auswahl im Admin-Panel. */
export const MEDAL_METRIC: Record<MedalMetric, string> = {
  MISSIONS: 'Eigene Einsätze abgeschlossen',
  HELPED: 'Bei Einsätzen anderer geholfen',
  MAJORS: 'Bei Großlagen dabei',
  SHARED: 'Einsätze für den Verbund freigegeben',
  PERSONS: 'Personen versorgt',
  CALLS: 'Notrufe richtig eingestuft',
  BEST_DAY: 'Einsätze an einem Tag',
  STREAK: 'Tage hintereinander im Einsatz',
  MEMBER_DAYS: 'Tage seit der Registrierung',
  ALLIANCE_DAYS: 'Tage im selben Verbund',
  POINTS: 'Punkte für den Rang',
  BUILDINGS: 'Eigene Gebäude',
  VEHICLES: 'Eigene Fahrzeuge',
  STAFF: 'Eigenes Personal',
  ORGS: 'Verschiedene Organisationen',
  MANUAL: 'Nur vom Team verliehen',
}

/** Verliehene zuerst, danach die, die am nächsten sind. Was nur das Team verleiht, steht ohne eigene Auszeichnung nicht dabei. */
export function sortMedals(list: MedalProgress[]): MedalProgress[] {
  const share = (m: MedalProgress) => Math.min(1, m.value / m.medal.target)
  return list.filter((m) => m.earnedAt || m.medal.metric !== 'MANUAL').sort((a, b) => {
    if (a.earnedAt && b.earnedAt) return b.earnedAt.localeCompare(a.earnedAt)
    return a.earnedAt ? -1 : b.earnedAt ? 1 : share(b) - share(a)
  })
}
