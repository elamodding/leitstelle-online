/** Hilfen, damit eine Abfrage ohne Neuigkeiten auf schwachen Geräten nicht alles neu zeichnen lässt. */

/** Gleicher Inhalt? Für Daten, wie sie der Server schickt. */
export function same(a: unknown, b: unknown): boolean {
  if (a === b) return true
  if (typeof a !== 'object' || typeof b !== 'object' || !a || !b) return false
  if (Array.isArray(a) || Array.isArray(b)) {
    return Array.isArray(a) && Array.isArray(b) && a.length === b.length && a.every((x, i) => same(x, b[i]))
  }
  const [x, y] = [a as Record<string, unknown>, b as Record<string, unknown>]
  const keys = Object.keys(x)
  return keys.length === Object.keys(y).length && keys.every((key) => key in y && same(x[key], y[key]))
}

/** Der bisherige Wert, wenn sich nichts geändert hat. */
export const keep = <T>(old: T, fresh: T): T => (same(old, fresh) ? old : fresh)

/** Neuer Bestand, in dem alles Unveränderte dasselbe Objekt bleibt. Hat sich gar nichts getan, bleibt auch die Sammlung dieselbe. */
export function keepMap<T extends { id: number }>(old: Map<number, T>, items: T[]): Map<number, T> {
  const ids = [...old.keys()]
  let changed = old.size !== items.length
  const result = new Map(items.map((item, i) => {
    const known = old.get(item.id)
    const kept = known && same(known, item) ? known : item
    if (kept !== known || ids[i] !== item.id) changed = true
    return [item.id, kept]
  }))
  return changed ? result : old
}

/** Sortiert nach `key`. Gruppen, in denen sich nichts geändert hat, bleiben dieselbe Liste wie in `old`. */
export function groupBy<T>(items: Iterable<T>, key: (item: T) => number | undefined, old: Map<number, T[]>): Map<number, T[]> {
  const result = new Map<number, T[]>()
  for (const item of items) {
    const k = key(item)
    if (k === undefined) continue
    const list = result.get(k)
    if (list) list.push(item)
    else result.set(k, [item])
  }
  for (const [k, list] of result) {
    const known = old.get(k)
    if (known && known.length === list.length && known.every((x, i) => x === list[i])) result.set(k, known)
  }
  return result
}

/**
 * Bündelt viele Aufrufe kurz hintereinander: Der erste wirkt sofort, die übrigen zusammen nach `gap()` Millisekunden.
 */
export function bundled(run: () => void, gap: () => number): () => void {
  let last = -Infinity
  let timer: ReturnType<typeof setTimeout> | undefined
  const fire = () => {
    timer = undefined
    last = performance.now()
    run()
  }
  return () => {
    if (timer !== undefined) return
    const wait = last + gap() - performance.now()
    if (wait <= 0) fire()
    else timer = setTimeout(fire, wait)
  }
}
