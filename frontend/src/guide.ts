import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { viewedPlayer } from './lib/api'
import { isRinging } from './lib/call'
import { basicHints, CLOSE_HINT, hintKey, LESSONS, NEXT_LESSONS, type Hint, type LessonKey } from './lib/guide'
import { tutorialStep } from './lib/tutorial'

/** Fenster, in denen man in Ruhe liest. Dort schweigen die Hinweise. */
const QUIET = ['tour', 'intro', 'help', 'inbox', 'settings', 'layout', 'account', 'graphics', 'graphicsReport', 'report', 'events', 'statistics', 'alliance']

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
  /** Nächste Lektion, die nach dem ersten Einsatz noch offen ist. */
  const next = computed(() => (ready.value && !running.value && settings.value?.learning ? NEXT_LESSONS.find((l) => !learned(l.key)) : undefined))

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
      : running.value ? basicHints(step.value, game.placing?.kind === 'building').filter((h) => !read.value.has(hintKey(h))) : []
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
    const lessons = [...new Set([...settings.value.lessons, ...finished.value])]
    const open = NEXT_LESSONS.some((l) => !lessons.includes(l.key))
    if (!open && settings.value.learning) game.toast('Geschafft, du kennst jetzt alles Wichtige!', 'success')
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

  return { station, own, vehicles, missions, step, running, next, lesson, index, last, hints, folded, learned, start, finish, advance, fold, restart, dismiss }
})
