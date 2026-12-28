import { computed, onBeforeUnmount, ref, watch } from 'vue'

/** Sucht von selbst, sobald beim Tippen eine kurze Pause entsteht. `now` sucht sofort, etwa mit der Eingabetaste. */
export function useTyping(text: () => string, search: () => void, wait = 300) {
  let timer: ReturnType<typeof setTimeout> | undefined
  const now = () => {
    clearTimeout(timer)
    search()
  }
  watch(text, () => {
    clearTimeout(timer)
    timer = setTimeout(search, wait)
  })
  onBeforeUnmount(() => clearTimeout(timer))
  return now
}

/** Zeigt von einer langen Liste erst den Anfang. `back` nennt, wonach es wieder von vorn losgeht, etwa ein neuer Suchtext. */
export function usePart<T>(list: () => T[], step = 50, back: () => unknown = () => undefined) {
  const size = ref(step)
  watch(back, () => (size.value = step))
  const part = computed(() => list().slice(0, size.value))
  const rest = computed(() => Math.max(0, list().length - size.value))
  return { part, rest, step, more: () => (size.value += step) }
}

/** Ein Klick in die Zeile zählt nur, wenn er keinen Knopf darin trifft und niemand gerade Text markiert. */
export function openRow(event: MouseEvent, action: () => void) {
  if ((event.target as Element).closest('button, a, input, select, label, dialog') || window.getSelection()?.toString()) return
  action()
}

/** Findet alle Wörter der Suche irgendwo im Text, ohne auf Groß und Klein zu achten. */
export function fits(search: string, ...texts: (string | number | undefined)[]): boolean {
  const all = texts.join(' ').toLowerCase()
  return search.toLowerCase().split(/\s+/).every((word) => all.includes(word))
}

/** So viele Spalten, dass `count` Kacheln möglichst volle Reihen ergeben, höchstens `most`. */
export function evenColumns(count: number, most: number): number {
  if (count <= most) return Math.max(1, count)
  const rows = Math.ceil(count / most)
  return Math.ceil(count / rows)
}
