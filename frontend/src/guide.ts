import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { viewedPlayer } from './lib/api'
import { isRinging } from './lib/call'
import { isUnfinished } from './lib/construction'
import { doneKey, goalList, nextGoal, skipKey, type GoalKey, type GoalState } from './lib/goals'
import { basicHints, CLOSE_HINT, hintKey, LESSONS, type Hint, type LessonKey } from './lib/guide'
import { tutorialStep } from './lib/tutorial'

/** Fenster, in denen man in Ruhe liest. Dort schweigen die Hinweise. */
const QUIET = ['tour', 'goals', 'practice', 'intro', 'help', 'inbox', 'settings', 'layout', 'account', 'graphics', 'graphicsReport', 'report', 'events', 'rewards', 'boosters', 'creator', 'creatorAsk', 'deviceAsk', 'social', 'discordAsk', 'discordRestoreAsk', 'globalSchools', 'statistics', 'alliance']

/** Steuert, welcher Hinweis gerade gezeigt wird: Einführung bis zum ersten Einsatz oder eine Lektion. */
export const useGuide = defineStore('guide', () => {
  const game = useGame()
  const own = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId))
  const station = computed(() => own.value.find((b) => b.slots > 0) ?? own.value[0])
  /** Mit dem angezeigten Status, auch eine Lagemeldung steht dort als 5. */
  const vehicles = computed(() => [...game.vehicles.values()].map((v) => ({ ...v, status: game.statusOf(v) })))
  const missions = computed(() => [...game.missions.values()].filter((m) => game.isMine({ userId: m.ownerId }) && !m.major))
  const step = computed(() => tutorialStep(own.value, vehicles.value, missions.value))

  const settings = computed(() => game.me?.settings)
  const ready = computed(() => game.phase === 'game' && !viewedPlayer && !!settings.value && !settings.value.setup)
  const running = computed(() => ready.value && !!settings.value?.tutorial)
  /** Sofort gemerkt, damit eine Lektion nicht von vorn beginnt, bis der Server sie gespeichert hat. */
  const finished = ref(new Set<LessonKey>())
  const learned = (key: LessonKey) => finished.value.has(key) || !!settings.value?.lessons.includes(key)

  const prices = computed<GoalState['prices']>(() => {
    const type = station.value && game.buildingType.get(station.value.typeId)
    if (!station.value || !type) return {}
    const cheapest = (list: number[]) => (list.length ? Math.min(...list) : undefined)
    return {
      slot: type.capacity.levels && game.levelPrice(type.capacity.levels, station.value.level + 1),
      vehicle: cheapest(game.vehicleTypes.filter((v) => v.active && v.allowedBuildings.includes(type.key) && !type.extensions.some((e) => e.unlocks.includes(v.key))).map(game.vehiclePrice)),
      station: cheapest(game.buildingTypes.filter((t) => t.active && t.baseSlots > 0 && !t.capacity.minBuildings && t.capacity.owner !== 'ALLIANCE').map((t) => game.buildingPrice(t, false))),
    }
  })
  /** Ziele nach dem ersten Einsatz, der Stand ergibt sich aus dem Spiel. */
  const goals = computed(() => goalList({
    slots: own.value.reduce((sum, b) => sum + b.slots + (isUnfinished(b) ? 0 : b.constructions.filter((c) => c.kind === 'LEVEL').length), 0),
    vehicles: game.vehicles.size,
    stations: own.value.length,
    recruiting: own.value.some((b) => !!b.campaign),
    presets: game.aao.length,
    calls: game.has('emergencyCalls') ? settings.value?.calls !== 'NONE' : undefined,
    alliance: !!game.alliance,
    simple: !!settings.value?.simple,
    lessons: [...(settings.value?.lessons ?? []), ...finished.value],
    prices: prices.value,
  }))
  // Ohne Gebäude, etwa nach der Übungsstadt, kommt erst die eigene Wache.
  const aiming = computed(() => ready.value && own.value.length > 0 && !running.value && !game.me?.practice && !!settings.value?.learning)
  /** Nächstes Ziel für die Leiste. */
  const next = computed(() => (aiming.value ? nextGoal(goals.value) : undefined))

  const lessonKey = ref<LessonKey>()
  const index = ref(0)
  const lesson = computed(() => (ready.value ? LESSONS.find((l) => l.key === lessonKey.value) : undefined))
  /** Gelesene Hinweise der Einführung und Sprechblasen, die jemand zugeklappt hat. */
  const read = ref(new Set<string>())
  const folded = ref(new Set<string>())

  // Bis der erste Einsatz kommt, ist Zeit für einen Blick auf den Bildschirm.
  watch(() => running.value && !lessonKey.value && !learned('screen') && (step.value === 'wait' || step.value === 'alarm'), (idle) => {
    if (idle) start('screen')
  })
  // Ein eben erreichtes Ziel wird gefeiert. Was beim Laden schon erreicht war, zählt nicht.
  watch(() => (aiming.value ? goals.value.filter((g) => g.reached).map((g) => g.key).join() : undefined), (now, before) => {
    if (now === undefined || before === undefined) return
    const old = before.split(',')
    const fresh = goals.value.find((g) => g.reached && !g.skipped && !old.includes(g.key))
    if (!fresh) return
    const following = nextGoal(goals.value)
    game.cheer = { title: 'Ziel erreicht', text: following ? `${fresh.title}: geschafft. Als Nächstes: ${following.title}.` : 'Das war das letzte Ziel. Ab jetzt bestimmst du, wie es weitergeht.' }
  })
  // Im Konto gemerkt. Ist alles geschafft oder übersprungen, verschwindet die Leiste.
  watch(() => (aiming.value ? goals.value.filter((g) => g.reached && !settings.value?.lessons.includes(doneKey(g.key))).map((g) => doneKey(g.key)).join() : ''), (fresh) => {
    if (!fresh || !settings.value) return
    const lessons = [...new Set([...settings.value.lessons, ...finished.value, ...fresh.split(',')])]
    void game.changeSettings({ lessons, learning: !!nextGoal(goals.value) })
  }, { immediate: true })
  watch(ready, (now) => {
    if (now) return
    lessonKey.value = undefined
    read.value.clear()
    folded.value.clear()
    finished.value.clear()
  })

  const ringing = computed(() => game.dialog?.kind === 'mission' && isRinging(game.missions.get(game.dialog.id)))
  const hints = computed<Hint[]>(() => {
    if (!ready.value || ringing.value || (game.dialog && QUIET.includes(game.dialog.kind))) return []
    const list = lesson.value ? lesson.value.steps[index.value] ?? []
      : running.value ? basicHints(step.value, game.placing?.kind === 'building', !!game.me?.practice).filter((h) => !read.value.has(hintKey(h))) : []
    return list.length ? [...list, CLOSE_HINT] : []
  })
  const last = computed(() => !!lesson.value && index.value === lesson.value.steps.length - 1)

  function start(key: LessonKey) {
    index.value = 0
    folded.value.clear()
    lessonKey.value = key
  }

  async function finish() {
    const key = lessonKey.value
    const fresh = !!key && !!settings.value && !learned(key)
    if (key) finished.value.add(key)
    lessonKey.value = undefined
    if (!fresh || !settings.value) return
    await game.changeSettings({ lessons: [...new Set([...settings.value.lessons, ...finished.value])] })
  }
  /** Ein Ziel, das man nicht möchte. Es bleibt in der Liste und lässt sich dort trotzdem erreichen. */
  async function skip(key: GoalKey) {
    if (!settings.value) return
    const lessons = [...new Set([...settings.value.lessons, skipKey(key)])]
    const open = goals.value.some((g) => !g.reached && !g.skipped && g.key !== key)
    await game.changeSettings({ lessons, learning: settings.value.learning && open })
  }

  /** „Weiter“ in der Sprechblase. */
  function advance(hint: Hint) {
    if (!lesson.value) read.value.add(hintKey(hint))
    else if (!last.value) index.value++
    else {
      // Das Fenster verdeckt sonst die Leiste mit der nächsten Lektion.
      game.dialog = null
      void finish()
    }
  }
  function fold(hint: Hint) {
    folded.value.add(hintKey(hint))
  }
  /** Einführung und Lektionen noch einmal von vorn. */
  async function restart() {
    finished.value.clear()
    read.value.clear()
    folded.value.clear()
    await game.changeSettings({ tutorial: true, learning: true, lessons: [] })
  }
  /** Lektionen nicht weiter anbieten, unter „Hilfe“ bleiben sie. */
  async function dismiss() {
    lessonKey.value = undefined
    await game.changeSettings({ tutorial: false, learning: false })
  }

  return { station, own, vehicles, missions, step, running, next, goals, skip, lesson, index, last, hints, folded, learned, start, finish, advance, fold, restart, dismiss }
})
