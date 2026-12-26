import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { api, viewedPlayer } from './lib/api'
import { isReady, questText } from './lib/quests'
import type { QuestOverview } from './lib/types'

/** Missionen des Spielers. Der Server sagt nur, dass sich etwas geändert hat, geladen wird danach. */
export const useQuests = defineStore('quests', () => {
  const game = useGame()
  const overview = ref<QuestOverview>()
  /** In der Übungsstadt, in einer temporären Sitzung und in der Leseansicht des Teams gibt es keine. */
  const available = computed(() => game.has('quests') && !!game.me && !viewedPlayer && !game.me.session && !game.me.practice)
  const rounds = computed(() => overview.value?.rounds ?? [])
  const ready = computed(() => rounds.value.reduce((sum, r) => sum + r.quests.filter(isReady).length, 0))
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  function show(next: QuestOverview, quiet = false) {
    const before = new Map(rounds.value.flatMap((r) => r.quests).map((q) => [q.id, q]))
    overview.value = next
    if (quiet) return
    const done = next.rounds.flatMap((r) => r.quests).filter((q) => isReady(q) && before.has(q.id) && !isReady(before.get(q.id)!))
    if (done.length) game.toast(done.length === 1 ? `Mission geschafft: ${questText(done[0]!.quest)}` : `${done.length} Missionen geschafft`, 'success')
  }

  async function load() {
    clearTimeout(timer)
    timer = undefined
    if (!available.value) return
    const id = ++latest
    try {
      const result = await api.quests()
      if (id === latest) show(result)
    } catch {
      // Beim nächsten Fortschritt oder Öffnen kommt der nächste Versuch.
    }
  }

  /** Mehrere Meldungen kurz nacheinander ergeben eine Abfrage. */
  function renew() {
    timer ??= setTimeout(() => void load(), 400)
  }

  async function claim(id?: number) {
    const result = await game.attempt(() => api.claimQuests(id))
    if (result) {
      latest++
      show(result.quests, true)
    }
    return result
  }

  watch([available, () => game.me?.id], () => {
    overview.value = undefined
    void load()
  }, { immediate: true })
  // Ist ein Zeitraum vorbei, gibt es neue. Etwas versetzt, damit nicht alle zugleich fragen.
  watch(() => rounds.value.some((r) => new Date(r.endsAt).getTime() <= game.now), (over) => {
    if (over) setTimeout(() => void load(), 1000 + Math.random() * 20_000)
  })

  return { available, overview, rounds, ready, load, renew, claim }
})
