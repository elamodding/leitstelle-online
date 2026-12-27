import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { api, viewedPlayer } from './lib/api'
import type { AllianceBoard } from './lib/types'

/** Termine, Umfragen und Forum des Verbunds. Der Server meldet nur, dass sich etwas geändert hat. */
export const useBoard = defineStore('board', () => {
  const game = useGame()
  const view = ref<AllianceBoard>()
  const failed = ref(false)
  const available = computed(() => game.has('allianceBoard') && !!game.alliance && !viewedPlayer && !game.me?.session)
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  async function load() {
    clearTimeout(timer)
    timer = undefined
    if (!available.value) return
    const id = ++latest
    try {
      const result = await api.board()
      if (id !== latest) return
      view.value = result
      failed.value = false
    } catch {
      if (id === latest) failed.value = true
    }
  }
  /** Etwas versetzt, damit nach einer Abstimmung nicht der ganze Verbund zugleich fragt. */
  function renew() {
    timer ??= setTimeout(() => void load(), 300 + Math.random() * 1500)
  }
  function show(next: AllianceBoard) {
    latest++
    view.value = next
    failed.value = false
  }

  /** Was noch auf eine Antwort wartet. */
  const dates = computed(() => view.value?.dates.filter((d) => !d.mine && Date.parse(d.endsAt) > game.now).length ?? 0)
  const polls = computed(() => view.value?.polls.filter((p) => p.open && Date.parse(p.endsAt) > game.now && !p.options.some((o) => o.mine)).length ?? 0)
  const topics = computed(() => view.value?.topics.filter((t) => t.unread).length ?? 0)
  const open = computed(() => (available.value ? dates.value + polls.value + topics.value : 0))

  watch([available, () => game.alliance?.id], () => {
    latest++
    view.value = undefined
    void load()
  }, { immediate: true })
  watch(() => game.connected, (connected) => connected && renew())

  return { available, view, failed, load, renew, show, dates, polls, topics, open }
})
