import type { PageKey } from './pages'
import type { AuditEntry } from './types'

export interface Change {
  key: string
  before?: string
  after?: string
}

const MAX_LENGTH = 160

/** Kam ein Text neu dazu oder fiel weg, gibt es keine Stelle zum Vergleichen, dann darf er länger sein. */
const MAX_ALONE = 1000

function show(value: unknown, most = MAX_LENGTH): string | undefined {
  if (value === undefined || value === null) return undefined
  const text = typeof value === 'object' ? JSON.stringify(value) : String(value)
  return text.length > most ? `${text.slice(0, most)} …` : text
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

/** Listen mit Einträgen vergleicht das Audit-Log Eintrag für Eintrag, sonst verschwände eine Änderung weit hinten in der Kürzung. */
const fieldsOf = (value: unknown): Record<string, unknown> | undefined =>
  isRecord(value) ? value : Array.isArray(value) && value.every(isRecord) ? Object.fromEntries(value.map((entry, i) => [i + 1, entry])) : undefined

/** Zwei lange Texte erst kurz vor der Stelle zeigen, an der sie sich unterscheiden. */
function showBoth(from: unknown, to: unknown): Pick<Change, 'before' | 'after'> {
  if (from === undefined || from === null || to === undefined || to === null) {
    const most = typeof (from ?? to) === 'string' ? MAX_ALONE : MAX_LENGTH
    return { before: show(from, most), after: show(to, most) }
  }
  if (typeof from !== 'string' || typeof to !== 'string' || Math.max(from.length, to.length) <= MAX_LENGTH) return { before: show(from), after: show(to) }
  let same = 0
  while (same < Math.min(from.length, to.length) && from[same] === to[same]) same++
  const start = same > 40 ? same - 40 : 0
  // Reicht die letzte Abweichung weiter, zählt sie mit: Sonst bliebe zum Beispiel eine geänderte IBAN unter dem ersten Unterschied verborgen.
  let tail = 0
  while (tail < Math.min(from.length, to.length) - same && from[from.length - 1 - tail] === to[to.length - 1 - tail]) tail++
  const part = (text: string) => show(`${start ? '… ' : ''}${text.slice(start)}`, Math.max(MAX_LENGTH, Math.min(MAX_ALONE, text.length - tail - start + 40)))
  return { before: part(from), after: part(to) }
}

/** Unterschiede zwischen Vorher und Nachher, Feld für Feld. Unveränderte Felder entfallen. */
export function changesOf(entry: Pick<AuditEntry, 'before' | 'after'>): Change[] {
  const { before, after } = entry
  if (!isRecord(before ?? {}) || !isRecord(after ?? {})) {
    return [{ key: 'Wert', before: show(before), after: show(after) }]
  }
  const old = (before ?? {}) as Record<string, unknown>
  const next = (after ?? {}) as Record<string, unknown>
  return [...new Set([...Object.keys(old), ...Object.keys(next)])].flatMap((key) => {
    const [from, to] = [old[key], next[key]]
    if (JSON.stringify(from) === JSON.stringify(to)) return []
    // Bei einem Objekt zählt nur, was sich darin unterscheidet. Kommt es neu dazu oder fällt es weg, stehen alle Felder da.
    const [left, right] = [fieldsOf(from ?? {}), fieldsOf(to ?? {})]
    const inner = left && right ? changesOf({ before: left, after: right }) : []
    return inner.length ? inner.map((c) => ({ ...c, key: `${key}.${c.key}` })) : [{ key, ...showBoth(from, to) }]
  })
}

/** Wozu ein Eintrag gehört, wie die Schlüssel in AuditService.Target. */
export const TARGET_LABEL: Record<string, string> = {
  player: 'Spieler', players: 'Alle Spieler', alliance: 'Verbünde', ticket: 'Tickets', mission: 'Einsätze', content: 'Spielinhalte', texts: 'Texte', callsigns: 'Funkrufnamen', icon: 'Symbole', video: 'Video-Fenster',
  settings: 'Einstellungen', ranks: 'Ränge', event: 'Events', holiday: 'Feiertage', reward: 'Belohnungen', quests: 'Missionen', medals: 'Auszeichnungen', milestones: 'Meilensteine', creator: 'Creator-Codes',
  announcement: 'Ankündigungen', popup: 'Pop-ups', news: 'Neuigkeiten', newsletter: 'Newsletter', forum: 'Forum', wiki: 'Wiki', donation: 'Spendenseite', bulk: 'Massenaktionen', deployment: 'Großlagen', staging: 'Bereitstellungsräume', 'global-school': 'Globale Schulen',
  ip: 'IP-Sperren', role: 'Team und Rechte', system: 'System und Server',
}
const PAGE_OF: Record<string, PageKey> = { player: 'spieler', alliance: 'verbuende', ticket: 'tickets' }
/** Die Akte zum Eintrag, falls es eine gibt. */
export function targetPage(entry: AuditEntry): { page: PageKey; id: string } | undefined {
  const page = entry.targetType && PAGE_OF[entry.targetType]
  return page && entry.targetId ? { page, id: entry.targetId } : undefined
}
