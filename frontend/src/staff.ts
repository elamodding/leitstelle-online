import { onUnmounted, ref, shallowRef, watch } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import type { Member } from './lib/types'

/** Personal aller Wachen. Lädt neu, sobald sich ein Gebäude ändert, der Server meldet darüber jede Einteilung. */
export function useStaff() {
  const game = useGame()
  const members = shallowRef<Member[]>([])
  const loaded = ref(false)
  let latest: Promise<boolean> = Promise.resolve(false)
  let request = 0
  let closed = false

  /** @returns falsch, wenn es keinen neuen Stand gibt */
  function reload(): Promise<boolean> {
    return latest = load()
  }
  async function load(): Promise<boolean> {
    const current = ++request
    const result = await game.attempt(() => api.personnel())
    if (closed) return false
    // Inzwischen läuft eine neuere Abfrage, erst deren Ergebnis zählt.
    if (current !== request) return latest
    if (!result) return false
    members.value = result
    loaded.value = true
    return true
  }
  // Bei vielen Meldungen kurz nacheinander reicht eine Abfrage.
  let timer: ReturnType<typeof setTimeout> | undefined
  watch(() => [...game.buildings.values()], () => {
    timer ??= setTimeout(() => {
      timer = undefined
      void reload()
    }, 300)
  })
  void reload()
  onUnmounted(() => {
    closed = true
    clearTimeout(timer)
  })
  return { members, loaded, reload }
}
