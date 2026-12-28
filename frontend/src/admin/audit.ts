import type { PageKey } from './pages'
import type { AuditEntry } from './types'

export interface Change {
  key: string
  before?: string
  after?: string
}

const MAX_LENGTH = 160

function show(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined
  const text = typeof value === 'object' ? JSON.stringify(value) : String(value)
  return text.length > MAX_LENGTH ? `${text.slice(0, MAX_LENGTH)} …` : text
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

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
    // Gibt es ein Objekt vorher und nachher, zählt nur, was sich darin unterscheidet.
    if (isRecord(from) && isRecord(to)) {
      return changesOf({ before: from, after: to }).map((c) => ({ ...c, key: `${key}.${c.key}` }))
    }
    return JSON.stringify(from) === JSON.stringify(to) ? [] : [{ key, before: show(from), after: show(to) }]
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
