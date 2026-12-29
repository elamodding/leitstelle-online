import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { viewedPlayer } from './lib/api'
import { isRinging } from './lib/call'
import { arrangeMissions, MISSION_SORTS, phaseOf, scopesOf, takesPlace, type MissionPhase, type MissionScope, type MissionSort } from './lib/mission'
import { lacking } from './lib/needs'
import { personsAtScene } from './lib/persons'
import type { PersonKind } from './lib/types'

const SORT_KEY = 'missionSort'
const HIDDEN_KEY = 'hiddenMissions'

/** Jedes Konto in diesem Browser merkt sich seine eigenen. */
function savedIds(user?: number): number[] {
  try {
    const ids: unknown = JSON.parse(localStorage.getItem(`${HIDDEN_KEY}.${user}`) ?? '[]')
    return Array.isArray(ids) ? ids.filter((id) => typeof id === 'number') : []
  } catch {
    return []
  }
}

/** Filter, Sortierung und Reihenfolge der Einsatzliste. Das Einsatzfenster blättert in derselben Reihenfolge. */
export const useMissionList = defineStore('missionList', () => {
  const game = useGame()
  /** Eingeschaltete Statusfilter. Leer = alle anzeigen. */
  const phases = ref(new Set<MissionPhase>())
  /** Eigene, freigegebene und Großlagen. Leer = alle anzeigen. */
  const scopes = ref(new Set<MissionScope>())
  /** Nur Einsätze mit wartenden Patienten oder Gefangenen. */
  const persons = ref(new Set<PersonKind>())
  const search = ref('')
  const saved = localStorage.getItem(SORT_KEY)
  const sort = ref<MissionSort>(MISSION_SORTS.find((s) => s === saved) ?? 'urgent')
  watch(sort, (value) => localStorage.setItem(SORT_KEY, value))

  /** Vom Spieler ausgeblendet, gemerkt auf diesem Gerät. Die Karte zeigt sie weiter. */
  const hidden = ref(new Set<number>())
  watch(() => game.me?.id, (id) => (hidden.value = new Set(savedIds(id))), { immediate: true, flush: 'sync' })
  const hiddenMissions = computed(() => [...game.shownMissions.values()].filter((m) => hidden.value.has(m.id)))
  /** Die Liste zeigt gerade die ausgeblendeten statt der übrigen Einsätze. */
  const showsHidden = ref(false)
  watch(hiddenMissions, (missions) => {
    if (!missions.length) showsHidden.value = false
  })

  function toggleHidden(id: number) {
    // Ein zweiter Tab kann inzwischen andere gemerkt haben.
    const show = hidden.value.has(id)
    if (!viewedPlayer) hidden.value = new Set(savedIds(game.me?.id))
    if (show) hidden.value.delete(id)
    else hidden.value.add(id)
    // Beendete Einsätze braucht sich niemand zu merken.
    hidden.value.forEach((old) => {
      if (!game.missions.has(old)) hidden.value.delete(old)
    })
    if (!viewedPlayer) localStorage.setItem(`${HIDDEN_KEY}.${game.me?.id}`, JSON.stringify([...hidden.value]))
  }

  const all = computed(() => showsHidden.value ? hiddenMissions.value : [...game.shownMissions.values()].filter((m) => !hidden.value.has(m.id)))
  /** Eigene Einsätze zählen auch ausgeblendet zur Höchstzahl. */
  const own = computed(() => [...game.shownMissions.values()].filter((m) => !m.major && m.ownerId === game.me?.id))
  const ownCount = computed(() => own.value.filter(takesPlace).length)
  /** Eigene, die obendrauf kommen. */
  const extraCount = computed(() => own.value.length - ownCount.value)
  const counts = computed(() => {
    const result = { open: 0, short: 0, enroute: 0, working: 0 }
    all.value.forEach((m) => result[phaseOf(m)]++)
    return result
  })
  const scopeCounts = computed(() => {
    const result = { own: 0, alliance: 0, major: 0 }
    all.value.forEach((m) => scopesOf(m, game.me?.id).forEach((s) => result[s]++))
    return result
  })
  const personCounts = computed(() => ({
    PATIENT: all.value.reduce((sum, m) => sum + personsAtScene(m, 'PATIENT').length, 0),
    PRISONER: all.value.reduce((sum, m) => sum + personsAtScene(m, 'PRISONER').length, 0),
  }))
  const visible = computed(() =>
    arrangeMissions(all.value, {
      phases: phases.value,
      scopes: scopes.value,
      me: game.me?.id,
      persons: persons.value,
      search: search.value,
      sort: sort.value,
      stations: [...game.buildings.values()],
    }),
  )

  function togglePhase(phase: MissionPhase) {
    if (!phases.value.delete(phase)) phases.value.add(phase)
  }

  function toggleScope(scope: MissionScope) {
    if (!scopes.value.delete(scope)) scopes.value.add(scope)
  }

  function togglePersons(kind: PersonKind) {
    if (!persons.value.delete(kind)) persons.value.add(kind)
  }

  /** Nachbar in der angezeigten Reihenfolge, am Ende geht es vorn weiter. */
  function neighbour(id: number, step: 1 | -1): number | undefined {
    const ids = visible.value.map((m) => m.id)
    if (!ids.length) return undefined
    const index = ids.indexOf(id)
    const next = index < 0 ? (step > 0 ? 0 : ids.length - 1) : (index + step + ids.length) % ids.length
    return ids[next] === id ? undefined : ids[next]
  }

  /** Nächster Einsatz, der noch ein ungeklärter Notruf ist oder dem auch mit den anfahrenden Fahrzeugen noch etwas fehlt. */
  function nextOpen(id: number): number | undefined {
    const list = visible.value
    const start = list.findIndex((m) => m.id === id) + 1
    return [...list.slice(start), ...list.slice(0, start)].find(
      (m) => m.id !== id && (isRinging(m) || lacking(m).length > 0),
    )?.id
  }

  return {
    phases, scopes, scopeCounts, toggleScope, persons, search, sort, all, counts, personCounts, visible, togglePhase, togglePersons, neighbour, nextOpen, hidden, hiddenMissions, showsHidden, toggleHidden, ownCount, extraCount,
  }
})
