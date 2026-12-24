import type { AllianceAd, Rank, TreasuryEntry } from './types'

/** Reihenfolge und Beschriftung wie in Rank.java. `power` entscheidet, wer über wem steht. */
const RANK_INFO: Record<Rank, { label: string; power: number }> = {
  LEADER: { label: 'Leitung', power: 3 },
  CO_LEADER: { label: 'Co-Leitung', power: 2 },
  TRAINING: { label: 'Ausbildung', power: 1 },
  FINANCE: { label: 'Finanzen', power: 1 },
  MODERATION: { label: 'Moderation', power: 1 },
  MEMBER: { label: 'Mitglied', power: 0 },
}

export const RANKS = Object.keys(RANK_INFO) as Rank[]
export const rankLabel = (rank: Rank) => RANK_INFO[rank].label
/** Nur wer über dem anderen Rang steht, darf ihn vergeben oder seinen Inhaber entfernen. */
export const isAbove = (rank: Rank, other: Rank) => RANK_INFO[rank].power > RANK_INFO[other].power

/** Zeilen je Antwort des Kassenauszugs, wie auf dem Server. */
export const TREASURY_PAGE = 50

/**
 * Führt geladene Zeilen des Kassenauszugs zusammen, neueste zuerst. Bei gleicher Nummer gilt die neu geladene Zeile,
 * denn die Abgabe eines Tages wächst in derselben Zeile.
 */
export function mergeEntries(old: TreasuryEntry[], page: TreasuryEntry[]): TreasuryEntry[] {
  const byId = new Map([...old, ...page].map((e) => [e.id, e]))
  return [...byId.values()].sort((a, b) => b.id - a.id)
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
