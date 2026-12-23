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
