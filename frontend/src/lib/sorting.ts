import { computed, ref, type Ref } from 'vue'

type Value = string | number

/** Sortierung einer Tabelle per Klick auf die Spaltenköpfe. Bei Gleichstand entscheidet die ID. */
export function useSorting<T extends { id: number }, K extends string>(
  rows: Ref<T[]>,
  columns: Record<K, (row: T) => Value>,
  initial: NoInfer<K>,
) {
  const key = ref(initial) as Ref<K>
  const descending = ref(false)
  const sorted = computed(() => {
    const value = columns[key.value]
    const sign = descending.value ? -1 : 1
    return [...rows.value].sort((a, b) => sign * compare(value(a), value(b)) || a.id - b.id)
  })
  function sortBy(next: K) {
    descending.value = key.value === next && !descending.value
    key.value = next
  }
  function ariaSort(column: K) {
    if (key.value !== column) return 'none'
    return descending.value ? 'descending' : 'ascending'
  }
  return { sorted, sortBy, ariaSort }
}

function compare(a: Value, b: Value): number {
  return typeof a === 'number' && typeof b === 'number' ? a - b : String(a).localeCompare(String(b), 'de', { numeric: true })
}
