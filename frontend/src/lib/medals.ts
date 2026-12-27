import type { EarnedMedal, Medal, MedalMetal, MedalMetric, MedalProgress, MedalShape, MedalSymbol } from './types'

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
  MALTESE: { name: 'Achtspitziges Kreuz', path: 'M25.5 24.7L32.0 27.5L38.5 24.7L35.3 38.7L49.3 35.5L46.5 42.0L49.3 48.5L35.3 45.3L38.5 59.3L32.0 56.5L25.5 59.3L28.7 45.3L14.7 48.5L17.5 42.0L14.7 35.5L28.7 38.7z' },
  PIN: { name: 'Achteckige Nadel', path: 'M38.5 26.3L47.7 35.5L47.7 48.5L38.5 57.7L25.5 57.7L16.3 48.5L16.3 35.5L25.5 26.3z' },
  SUN: { name: 'Strahlenkranz', path: 'M32.0 23.5L34.7 28.3L39.1 24.9L39.8 30.4L45.1 28.9L43.6 34.2L49.1 34.9L45.7 39.3L50.5 42.0L45.7 44.7L49.1 49.1L43.6 49.8L45.1 55.1L39.8 53.6L39.1 59.1L34.7 55.7L32.0 60.5L29.3 55.7L24.9 59.1L24.2 53.6L18.9 55.1L20.4 49.8L14.9 49.1L18.3 44.7L13.5 42.0L18.3 39.3L14.9 34.9L20.4 34.2L18.9 28.9L24.2 30.4L24.9 24.9L29.3 28.3z' },
  CLASP: { name: 'Spange', path: 'M13 31h38l3 4v14l-3 4H13l-3-4V35z' },
}
/** Bilder für die Mitte, gezeichnet um den Punkt 0/0 mit höchstens acht Einheiten nach jeder Seite. */
export const SYMBOL: Record<MedalSymbol, { name: string; path: string }> = {
  PLUS: { name: 'Kreuz', path: 'M0-5V5M-5 0H5' },
  FLAME: { name: 'Flamme', path: 'M0-7C1-3 5-2 5 2A5 5 0 0 1-5 2C-5 0-3-1-3-3-1-2 0-4 0-7z' },
  PULSE: { name: 'Herzschlag', path: 'M-8 0h4l2-5 4 10 2-5h4' },
  BADGE: { name: 'Dienstmarke', path: 'M0-7 6-4V1C6 4 3 6 0 7-3 6-6 4-6 1V-4zM-2.5 0H2.5M0-2.5V2.5' },
  GEAR: { name: 'Zahnrad', path: 'M3 0A3 3 0 1 1-3 0 3 3 0 1 1 3 0M0-7v3M0 4v3M-7 0h3M4 0h3M-5-5l2 2M3 3l2 2M5-5 3-3M-3 3l-2 2' },
  WAVE: { name: 'Wellen', path: 'M-7-3q1.75-3 3.5 0t3.5 0 3.5 0 3.5 0M-7 3q1.75-3 3.5 0t3.5 0 3.5 0 3.5 0' },
  PEAK: { name: 'Berge', path: 'M-8 5-2-5 1 0 3-3 8 5z' },
  ANCHOR: { name: 'Anker', path: 'M0-3V7M-3 0H3M-6 2C-6 6-3 7 0 7S6 6 6 2M1.7-4.7A1.7 1.7 0 1 1-1.7-4.7 1.7 1.7 0 1 1 1.7-4.7' },
  EAGLE: { name: 'Schwingen', path: 'M0-6V6M0-2C-3-6-6-5-8-6-8-1-5 2 0 2M0-2C3-6 6-5 8-6 8-1 5 2 0 2M-2 6H2' },
  KEY: { name: 'Schlüssel', path: 'M-1-3A3 3 0 1 1-7-3 3 3 0 1 1-1-3M-1.5-1 6 5M4 3.5 5.5 1.5M2 2 3.5 0' },
  BOLT: { name: 'Blitz', path: 'M2-7-4 1H0L-2 7 4-1H0z' },
  HOOK: { name: 'Haken', path: 'M0-7V0M3 3A3 3 0 0 1-3 3M0 0A3 3 0 0 1 3 3M-2-7H2' },
  TREE: { name: 'Baum', path: 'M0-7 5 0H2.5L6 4H-6L-2.5 0H-5zM0 4V7' },
  WIND: { name: 'Wind', path: 'M-7-2H3A2.5 2.5 0 1 0 .5-4.5M-7 2H5A2.5 2.5 0 1 1 2.5 4.5M-7 5h5' },
  SNOW: { name: 'Schneeflocke', path: 'M0-7V7M-6-3.5 6 3.5M-6 3.5 6-3.5M-2-6 0-4 2-6M-2 6 0 4 2 6' },
  ROAD: { name: 'Straße', path: 'M-6 7-2-7M6 7 2-7M0-6v2M0-1V1M0 4V6' },
  RAIL: { name: 'Gleis', path: 'M-3-7V7M3-7V7M-6-4H6M-6 0H6M-6 4H6' },
  HEART: { name: 'Herz', path: 'M0 6C-9 0-6-6-3-6-1-6 0-4 0-3 0-4 1-6 3-6 6-6 9 0 0 6z' },
  PAW: { name: 'Pfote', path: 'M0 0C3 0 5 3 4 5S1 5 0 5-3 7-4 5-3 0 0 0M-5-2v.1M-2-5v.1M2-5v.1M5-2v.1' },
  LENS: { name: 'Lupe', path: 'M3-2A4 4 0 1 1-5-2 4 4 0 1 1 3-2M2 1 7 6' },
  DROP: { name: 'Tropfen', path: 'M0-7C3-3 5 0 5 2.5A5 5 0 0 1-5 2.5C-5 0-3-3 0-7z' },
  ROPE: { name: 'Seil', path: 'M0-7V7M0-4C4-3 4 0 0 1S-4 5 0 6' },
  TICKET: { name: 'Eintrittskarte', path: 'M-7-4H7V-1.5A1.5 1.5 0 0 0 7 1.5V4H-7V1.5A1.5 1.5 0 0 0-7-1.5zM2-4V4' },
  PLANE: { name: 'Flugzeug', path: 'M0-7V6M0-2-7 2M0-2 7 2M0 4-3 6M0 4 3 6' },
  BARN: { name: 'Scheune', path: 'M-6 6V-1L0-6 6-1V6zM-2 6V1H2V6' },
  HOUSE: { name: 'Haus', path: 'M-7 0 0-6 7 0M-5-1V6H5V-1M-1 6V2H1V6' },
  MOON: { name: 'Mond', path: 'M2-7A7 7 0 1 0 7 3 6 6 0 0 1 2-7z' },
  CALENDAR: { name: 'Kalender', path: 'M-6-5H6V6H-6zM-6-1H6M-3-7v3M3-7v3' },
  HAND: { name: 'Händedruck', path: 'M-7-2-3-4 1-2 5-4 7-2V2L1 6-4 3-7 2zM1-2-1 1 2 2' },
  STAR: { name: 'Stern', path: 'M0-7 1.9-2.3 7-2.2 3 1 4.3 6 0 3.2-4.3 6-3 1-7-2.2-1.9-2.3z' },
  CROWN: { name: 'Krone', path: 'M-7 5-7-4-3 0 0-6 3 0 7-4V5z' },
  LAUREL: { name: 'Lorbeer', path: 'M-2 6C-7 4-7-2-4-6M2 6C7 4 7-2 4-6M-6-1-3-2M-6 2-3 1M6-1 3-2M6 2 3 1' },
  BOOK: { name: 'Buch', path: 'M0-4C-2-6-5-6-7-5V5C-5 4-2 4 0 6 2 4 5 4 7 5V-5C5-6 2-6 0-4zM0-4V6' },
  PHONE: { name: 'Telefon', path: 'M-5-6-2-6-1-2-3-1C-2 2-1 3 1 4L2 2 6 3V6C0 7-6 0-5-6z' },
  BRICK: { name: 'Mauer', path: 'M-7-5H7V5H-7zM-7 0H7M0-5V0M-3.5 0V5M3.5 0V5' },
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
  DUTY_DAYS: 'Tage mit mindestens einem eigenen Einsatz',
  NIGHTS: 'Eigene Einsätze zwischen 22 und 6 Uhr',
  WEEKENDS: 'Eigene Einsätze am Wochenende',
  HOLIDAYS: 'Eigene Einsätze an Weihnachten, Silvester und Neujahr',
  GUARDS: 'Absicherungen begleitet',
  CHASES: 'Verfolgungsfahrten beendet',
  PATIENTS: 'Patienten behandelt',
  PRISONERS: 'Personen festgenommen',
  VARIETY: 'Verschiedene Einsatzstichworte',
  EVENTS: 'Einsätze aus Verbandsevents',
  QUESTS: 'Belohnungen für Missionen abgeholt',
  TRAINED: 'Personal mit Lehrgang',
  VETERAN: 'Meiste Einsätze einer Einsatzkraft',
  FRIENDS: 'Freunde im Spiel',
  MANUAL: 'Nur vom Team verliehen',
}

/** Eine Auszeichnung mit allen Stufen, die niedrigste zuerst. */
export interface MedalSeries {
  key: string
  /** Name ohne die Stufe. */
  name: string
  group: MedalGroup
  steps: MedalProgress[]
  /** Die nächste, die noch fehlt. */
  next?: MedalProgress
}
export type MedalGroup = 'SERVICE' | 'TOPIC' | 'MISSIONS' | 'TOGETHER' | 'BUILD' | 'TEAM'
export const MEDAL_GROUP: Record<MedalGroup, string> = {
  SERVICE: 'Dienstzeit', MISSIONS: 'Einsätze', TOPIC: 'Besondere Lagen', TOGETHER: 'Miteinander', BUILD: 'Aufbau', TEAM: 'Vom Team',
}
const GROUPS: Partial<Record<MedalMetric, MedalGroup>> = {
  DUTY_DAYS: 'SERVICE', STREAK: 'SERVICE', MEMBER_DAYS: 'SERVICE', NIGHTS: 'SERVICE', WEEKENDS: 'SERVICE', HOLIDAYS: 'SERVICE',
  HELPED: 'TOGETHER', MAJORS: 'TOGETHER', SHARED: 'TOGETHER', ALLIANCE_DAYS: 'TOGETHER', EVENTS: 'TOGETHER', FRIENDS: 'TOGETHER',
  BUILDINGS: 'BUILD', VEHICLES: 'BUILD', STAFF: 'BUILD', ORGS: 'BUILD', TRAINED: 'BUILD', VETERAN: 'BUILD', POINTS: 'BUILD', MANUAL: 'TEAM',
}
export const medalGroup = (medal: Medal): MedalGroup => (medal.words ? 'TOPIC' : GROUPS[medal.metric] ?? 'MISSIONS')

const seriesKey = (medal: Medal) => /^(.+)-[1-9]$/.exec(medal.key)?.[1] ?? medal.key

export function highestMedals(list: EarnedMedal[]): EarnedMedal[] {
  const best = new Map<string, EarnedMedal>()
  for (const m of list) {
    const other = best.get(seriesKey(m.medal))
    if (!other || other.medal.target < m.medal.target) best.set(seriesKey(m.medal), m)
  }
  return list.filter((m) => best.get(seriesKey(m.medal)) === m)
}

/** Fasst die Stufen „-1“, „-2“ … einer Auszeichnung zusammen. Zuerst kommen die, bei denen am wenigsten fehlt, fertige am Ende. */
export function medalSeries(list: MedalProgress[]): MedalSeries[] {
  const found = new Map<string, MedalProgress[]>()
  for (const m of list) {
    if (!m.earnedAt && m.medal.metric === 'MANUAL') continue
    const key = seriesKey(m.medal)
    found.set(key, [...(found.get(key) ?? []), m])
  }
  const share = (s: MedalSeries) => (s.next ? Math.min(1, s.next.value / s.next.medal.target) : -1)
  return [...found].map(([key, steps]) => {
    steps.sort((a, b) => a.medal.target - b.medal.target)
    const first = steps[0]!.medal
    return { key, name: steps.length > 1 ? first.name.replace(/ in (Bronze|Silber|Gold|Platin)$/, '') : first.name, group: medalGroup(first), steps, next: steps.find((m) => !m.earnedAt) }
  }).sort((a, b) => share(b) - share(a))
}
