import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { api, viewedPlayer } from './lib/api'
import { spread } from './lib/live'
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
  const failed = ref(false)
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  let again: ReturnType<typeof setTimeout> | undefined

  function show(next: QuestOverview, quiet = false) {
    const before = new Map(rounds.value.flatMap((r) => r.quests).map((q) => [q.id, q]))
    overview.value = next
    if (quiet) return
    const done = next.rounds.flatMap((r) => r.quests).filter((q) => isReady(q) && before.has(q.id) && !isReady(before.get(q.id)!))
    const of = next.rounds.find((r) => r.quests.includes(done[0]!))
    if (done.length) game.toast(done.length === 1 ? `Mission geschafft: ${questText(done[0]!.quest, of?.holiday)}` : `${done.length} Missionen geschafft`, 'success')
  }

  async function load() {
    clearTimeout(timer)
    clearTimeout(again)
    timer = undefined
    if (!available.value) return
    const id = ++latest
    try {
      const result = await api.quests()
      if (id !== latest) return
      failed.value = false
      show(result)
    } catch {
      if (id !== latest) return
      failed.value = true
      again = setTimeout(() => void load(), 60_000)
    }
  }

  /** Mehrere Meldungen kurz nacheinander ergeben eine Abfrage. */
  function renew(pause = 400) {
    timer ??= setTimeout(() => void load(), pause)
  }

  async function claim(id?: number) {
    const result = await game.attempt(() => api.claimQuests(id))
    if (result) {
      latest++
      show(result.quests, true)
    } else {
      // Kurz nach Mitternacht kann das Abholen scheitern, weil schon neue Missionen da sind.
      void load()
    }
    return result
  }

  /** Eine Figur wurde angeklickt. Ein verlorener Klick ist keine Meldung wert, danach stimmt der Stand wieder. */
  async function catchFigure() {
    const id = ++latest
    try {
      const result = await api.catchFigure()
      if (id === latest) show(result)
    } catch {
      void load()
    }
  }

  watch([available, () => game.me?.id], () => {
    overview.value = undefined
    void load()
  }, { immediate: true })
  // Während einer Unterbrechung kann eine Meldung verloren gehen.
  watch(() => game.connected, (connected) => connected && renew(spread()))
  // Beginnt ein Feiertag, kommen seine Missionen dazu, ändert ihn das Team, ändern sie sich mit.
  watch(() => game.holiday && [game.holiday.key, game.holiday.endsAt, game.holiday.catchSeconds, game.holiday.missions].join(), () => setTimeout(() => void load(), 1000 + Math.random() * 20_000))
  // Ist ein Zeitraum vorbei, gibt es neue. Etwas versetzt, damit nicht alle zugleich fragen.
  watch(() => rounds.value.some((r) => new Date(r.endsAt).getTime() <= game.now), (over) => {
    if (over) setTimeout(() => void load(), 1000 + Math.random() * 20_000)
  })

  return { available, failed, overview, rounds, ready, load, renew, claim, catchFigure }
})
