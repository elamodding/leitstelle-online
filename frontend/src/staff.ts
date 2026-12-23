import { onUnmounted, ref, shallowRef, watch } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import type { Member } from './lib/types'

/** Personal aller Wachen. Lädt neu, sobald sich ein Gebäude ändert, der Server meldet darüber jede Einteilung. */
export function useStaff() {
  const game = useGame()
  const members = shallowRef<Member[]>([])
  const loaded = ref(false)
  let request = 0

  async function reload() {
    const current = ++request
    const result = await game.attempt(() => api.personnel())
    if (current !== request || !result) return
    members.value = result
    loaded.value = true
  }
  watch(() => [...game.buildings.values()], reload, { immediate: true })
  onUnmounted(() => request++)
  return { members, loaded, reload }
}
