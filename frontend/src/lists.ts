import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { useGame } from './game'
import { api, viewedPlayer } from './lib/api'
import { spread } from './lib/live'
import type { AllianceFunds, Bank, Blueprint, BoardSummary, ClinicOverview, Feature, Market, PlannedSite, PlanOverview } from './lib/types'

/**
 * Eigene Liste, die sich neu lädt, sobald der Server eine Änderung meldet.
 *
 * @param pending Läuft noch etwas, bleibt sie auch bei abgeschalteter Funktion erreichbar.
 */
function liveList<T>(feature: Feature, fetch: () => Promise<T>, pending?: (data: T) => boolean) {
  const game = useGame()
  const data = ref<T>()
  const loadable = computed(() => (game.has(feature) || !!pending) && !!game.me && !viewedPlayer && !game.me.session)
  const available = computed(() => loadable.value && (game.has(feature) || !!data.value && !!pending?.(data.value as T)))
  let latest = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  async function load() {
    clearTimeout(timer)
    timer = undefined
    if (!loadable.value) return
    const id = ++latest
    try {
      const result = await fetch()
      if (id === latest) data.value = result as typeof data.value
    } catch {
      // Beim nächsten Öffnen oder der nächsten Meldung klappt es wieder.
    }
  }
  function renew(pause = 300) {
    timer ??= setTimeout(() => void load(), pause)
  }
  async function change(action: () => Promise<T>) {
    const result = await game.attempt(action)
    if (!result) return false
    latest++
    data.value = result as typeof data.value
    return true
  }
  watch([loadable, () => game.has(feature), () => game.me?.id, () => game.alliance?.id], () => {
    data.value = undefined
    void load()
  }, { immediate: true })
  watch(() => game.connected, (connected) => connected && renew(spread()))
  return { available, data, load, renew, change }
}

/** Vorgemerkte Bauplätze. */
export const useSites = defineStore('sites', () => liveList<PlannedSite[]>('sitePlans', () => api.plannedSites()))
/** Laufende Baupläne. Auch bei abgeschalteter Funktion sichtbar, solange es welche gibt. */
export const useBlueprints = defineStore('blueprints', () => liveList<Blueprint[]>('blueprints', () => api.blueprints(), (b) => b.length > 0))
/** Aufträge mit festem Beginn und geplante Ablösungen. */
export const usePlans = defineStore('plans', () => liveList<PlanOverview>('missionPlans', () => api.plans(), (p) => p.reliefs.length > 0 || p.plans.some((x) => x.accepted)))
/** Lagetafeln aller sichtbaren Einsätze. `changes` zählt die Meldungen je Einsatz, damit eine offene Tafel nachlädt. */
export const useMissionBoards = defineStore('missionBoards', () => {
  const base = liveList<BoardSummary[]>('missionBoards', () => api.missionBoards())
  const changes = ref<Record<number, number>>({})
  const byMission = computed(() => new Map((base.data.value ?? []).map((b) => [b.missionId, b])))
  function changed(board: BoardSummary) {
    changes.value[board.missionId] = (changes.value[board.missionId] ?? 0) + 1
    if (base.data.value) base.data.value = [...base.data.value.filter((b) => b.missionId !== board.missionId), board]
  }
  return { ...base, changes, byMission, changed }
})
/** Fahrzeugmarkt im Verbund und verliehene Fahrzeuge. */
export const useMarket = defineStore('market', () => {
  const game = useGame()
  const base = liveList<Market>('vehicleTrade', () => api.market(), (m) => m.loans.length > 0)
  const loanOf = (vehicleId: number) => base.data.value?.loans.find((l) => l.vehicleId === vehicleId)
  /** Verliehene Fahrzeuge dieser Wache. Ihr Stellplatz bleibt belegt. */
  const lentFrom = (buildingId: number) => base.data.value?.loans.filter((l) => l.homeId === buildingId && l.ownerId === game.me?.id) ?? []
  /** Angebote der anderen. */
  const incoming = computed(() => base.data.value?.offers.filter((o) => o.sellerId !== game.me?.id) ?? [])
  return { ...base, loanOf, lentFrom, incoming }
})
/** Eigene Kliniken und die des Verbunds. `changes` zählt die Meldungen je Klinik, damit ein offenes Fenster nachlädt. */
export const useClinics = defineStore('clinics', () => {
  const base = liveList<ClinicOverview[]>('clinics', () => api.clinics())
  const changes = ref<Record<number, number>>({})
  const trips = computed(() => [...new Map((base.data.value ?? []).flatMap((c) => c.trips).map((t) => [t.id, t])).values()])
  function touched(id: number, traffic: boolean) {
    changes.value[id] = (changes.value[id] ?? 0) + 1
    // Die Karte braucht nur die Fahrten. Den Rest zeigt das Fenster, solange es offen ist.
    if (traffic || watched.value) base.renew()
  }
  const watched = ref(false)
  return { ...base, changes, trips, touched, watched }
})
export const useBank = defineStore('bank', () => liveList<Bank>('bank', () => api.bank(), (b) => !!b.credit))
/** Ausgaben der Verbundskasse: Projekte, Booster, Zuschüsse und Wochenziele. */
export const useFunds = defineStore('funds', () => {
  const game = useGame()
  const base = liveList<AllianceFunds>('allianceFunds', () => api.allianceFunds())
  const available = computed(() => base.available.value && !!game.alliance)
  /** Anträge, über die ich entscheiden darf. */
  const waiting = computed(() => (game.can('FINANCE') ? base.data.value?.grants.filter((g) => g.state === 'OPEN' && (g.userId !== game.me?.id || game.alliance?.rank.kind === 'LEADER')) ?? [] : []))
  /** So viel zahlt der Verbund mir beim nächsten Kauf dieses Fahrzeugs dazu. */
  const granted = (key: string, price: number) => (available.value ? Math.min(price, base.data.value?.grants.find((g) => g.userId === game.me?.id && g.state === 'APPROVED' && g.vehicleType === key)?.amount ?? 0) : 0)
  return { ...base, available, waiting, granted }
})
