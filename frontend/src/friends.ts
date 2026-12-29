import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { api, viewedPlayer } from './lib/api'
import { spread } from './lib/live'
import type { Friend } from './lib/types'

/** Freundesliste. Sie lädt sich neu, sobald der Server eine Änderung meldet. */
export const useFriends = defineStore('friends', () => {
  const game = useGame()
  const list = ref<Friend[]>()
  const available = computed(() => game.has('friends') && !!game.me && !viewedPlayer && !game.me.session)
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  async function load() {
    clearTimeout(timer)
    timer = undefined
    if (!available.value) return
    const id = ++latest
    try {
      const result = await api.friends()
      if (id === latest) list.value = result
    } catch {
      // Beim nächsten Öffnen oder der nächsten Meldung klappt es wieder.
    }
  }
  function renew(pause = 300) {
    timer ??= setTimeout(() => void load(), pause)
  }
  async function change(action: () => Promise<Friend[]>) {
    const result = await game.attempt(action)
    if (!result) return false
    latest++
    list.value = result
    return true
  }
  const incoming = computed(() => list.value?.filter((f) => f.state === 'INCOMING').length ?? 0)
  const of = (id: number) => list.value?.find((f) => f.userId === id)

  watch([available, () => game.me?.id], () => {
    list.value = undefined
    void load()
  }, { immediate: true })
  watch(() => game.connected, (connected) => connected && renew(spread()))

  return { available, list, incoming, of, load, renew, change }
})
