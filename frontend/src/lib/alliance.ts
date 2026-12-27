import type { AllianceAd, GoalKind, GrantState, Rank, RankDraft, Right, TreasuryEntry } from './types'

/** Was ein Rang erlaubt, in der Reihenfolge der Anzeige. */
export const RIGHTS: { key: Right; label: string; hint: string }[] = [
  { key: 'PROFILE', label: 'Verbund gestalten', hint: 'Name, Beschreibung, Regeln, Logo und Banner ändern' },
  { key: 'NOTICE', label: 'Mitteilungen', hint: 'Mitteilung der Leitung schreiben' },
  { key: 'MEMBERS', label: 'Mitglieder', hint: 'Bewerbungen bearbeiten, einladen und Mitglieder darunter entfernen' },
  { key: 'RANKS', label: 'Ränge vergeben', hint: 'Mitgliedern darunter einen niedrigeren Rang geben' },
  { key: 'FINANCE', label: 'Kasse', hint: 'Abgabe festlegen, alle Verbundsgebäude bauen und Geld für Projekte, Booster, Zuschüsse und Wochenziele ausgeben' },
  { key: 'SCHOOLS', label: 'Schulen', hint: 'Schulen des Verbunds bauen und erweitern' },
  { key: 'MAJOR', label: 'Großlagen', hint: 'Großlagen starten und beenden' },
  { key: 'EVENTS', label: 'Events', hint: 'Verbandsevents starten und beenden' },
  { key: 'CHAT', label: 'Chat', hint: 'Nachrichten anderer im Chat und im Forum löschen' },
  { key: 'BOARD', label: 'Termine und Umfragen', hint: 'Termine und Umfragen anlegen, Themen im Forum anheften und schließen' },
  { key: 'RADIO', label: 'Sprechwünsche', hint: 'Sprechwünsche der anderen Mitglieder beantworten, außer jemand möchte das nicht' },
]
/** Seiten des Verbundfensters. */
export const PAGES = [
  { key: 'overview', label: 'Übersicht', icon: 'windows' },
  { key: 'calendar', label: 'Kalender', icon: 'calendar' },
  { key: 'polls', label: 'Umfragen', icon: 'chart' },
  { key: 'forum', label: 'Forum', icon: 'radio' },
  { key: 'members', label: 'Mitglieder und Ränge', icon: 'people' },
  { key: 'requests', label: 'Bewerbungen', icon: 'mail' },
  { key: 'treasury', label: 'Kasse', icon: 'coins' },
  { key: 'funds', label: 'Projekte und Booster', icon: 'up' },
  { key: 'grants', label: 'Zuschüsse und Ziele', icon: 'gift' },
  { key: 'buildings', label: 'Gebäude', icon: 'stations' },
  { key: 'courses', label: 'Lehrgänge', icon: 'school' },
  { key: 'majors', label: 'Großlagen', icon: 'missions' },
  { key: 'events', label: 'Events', icon: 'bolt' },
  { key: 'market', label: 'Fahrzeugmarkt', icon: 'coins' },
  { key: 'ads', label: 'Werbung', icon: 'radio' },
  { key: 'rules', label: 'Regeln', icon: 'rules' },
  { key: 'profile', label: 'Gestalten', icon: 'palette' },
] as const
export const MAX_RANKS = 20
/** Nur wer über dem anderen Rang steht, darf ihn vergeben oder seinen Inhaber entfernen. */
export const isAbove = (rank: Rank, other: Rank) => rank.position < other.position
export const allianceImageUrl = (id: string) => `/api/v1/alliance-images/${id}`

/** Verschiebt einen Rang um einen Platz. Oben bleibt die Leitung, unten der Rang für neue Mitglieder. */
export function moveRank(ranks: RankDraft[], index: number, by: -1 | 1): RankDraft[] {
  const to = index + by
  if (index < 1 || to < 1 || index > ranks.length - 2 || to > ranks.length - 2) return ranks
  const next = [...ranks]
  ;[next[index], next[to]] = [next[to]!, next[index]!]
  return next
}

/** Zeilen je Antwort des Kassenauszugs, wie auf dem Server. */
export const TREASURY_PAGE = 50

/**
 * Führt geladene Zeilen des Kassenauszugs zusammen, neueste zuerst. Bei gleicher Nummer gilt die neu geladene Zeile,
 * denn die Abgabe eines Tages wächst in derselben Zeile. Mit jeder Einnahme rückt sie nach oben und bekommt eine neue
 * Nummer, die alte Zeile fällt dann weg.
 */
export function mergeEntries(old: TreasuryEntry[], page: TreasuryEntry[]): TreasuryEntry[] {
  const byId = new Map([...old, ...page].map((e) => [e.id, e]))
  const days = new Set<string>()
  return [...byId.values()].sort((a, b) => b.id - a.id).filter((e) => {
    const day = e.taxDay && `${e.taxDay} ${e.member ?? ''}`
    if (!day) return true
    return !days.has(day) && !!days.add(day)
  })
}

/**
 * Arbeitet die neueste Seite ein. Schließt sie nicht an die vorhandenen Zeilen an, läge dazwischen eine Lücke,
 * dann beginnt der Auszug neu (`restarted`).
 */
export function refreshEntries(old: TreasuryEntry[], newest: TreasuryEntry[]) {
  const restarted = !old.length || (newest.length === TREASURY_PAGE && newest.at(-1)!.id > old[0]!.id)
  return { entries: restarted ? newest : mergeEntries(old, newest), restarted }
}

export const AD_STATE: Record<AllianceAd['state'], string> = { RUNNING: 'läuft', DONE: 'vollständig gesendet', STOPPED: 'vorzeitig beendet' }

/** Ziele, auf die ein Verbund eine Prämie aussetzen kann. */
export const GOAL_KINDS: Record<GoalKind, { label: string; unit: string }> = {
  MISSIONS: { label: 'Eigene Einsätze abschließen', unit: 'Einsätze' },
  HELP: { label: 'Bei Einsätzen anderer helfen', unit: 'Einsätze' },
  TASKS: { label: 'Aufgaben der Lagetafel lösen', unit: 'Aufgaben' },
}
export const GRANT_STATE: Record<GrantState, string> = { OPEN: 'Wartet auf eine Entscheidung', APPROVED: 'Zugesagt', USED: 'Eingelöst', REJECTED: 'Abgelehnt', EXPIRED: 'Abgelaufen', WITHDRAWN: 'Zurückgezogen' }
