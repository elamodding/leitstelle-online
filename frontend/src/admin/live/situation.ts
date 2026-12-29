import { onBeforeUnmount, onMounted, ref, shallowRef, triggerRef } from 'vue'
import { isHome } from '@/lib/courses'
import { connectLive, watchSleep, type Live } from '@/lib/live'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { AdminEvent, LiveMission, LiveVehicle, Situation } from '../types'

const RESYNC_MS = 120_000

/** Diese Fahrzeuge stehen auf der Wache und gehören nicht auf die Karte. */
const isParked = (vehicle: LiveVehicle) => isHome(vehicle)

export interface SituationState {
  missions: Map<number, LiveMission>
  vehicles: Map<number, LiveVehicle>
}

/** Arbeitet eine Meldung ein. Ergebnis: welcher Teil sich geändert hat. */
export function applyEvent(state: SituationState, event: AdminEvent): 'missions' | 'vehicles' | undefined {
  switch (event.type) {
    case 'mission': {
      const old = state.missions.get(event.data.id)
      if (old && old.version > event.data.version) return undefined
      state.missions.set(event.data.id, event.data)
      return 'missions'
    }
    case 'mission.removed':
      return state.missions.delete(event.data.id) ? 'missions' : undefined
    case 'vehicle': {
      const old = state.vehicles.get(event.data.id)
      if (old && old.version > event.data.version) return undefined
      if (isParked(event.data)) return state.vehicles.delete(event.data.id) ? 'vehicles' : undefined
      state.vehicles.set(event.data.id, event.data)
      return 'vehicles'
    }
    default:
      return undefined
  }
}

/** Lage aller Spieler: einmal laden, danach Änderungen über den Live-Kanal der Verwaltung. */
export function useSituation() {
  const admin = useAdmin()
  const missions = shallowRef(new Map<number, LiveMission>())
  const vehicles = shallowRef(new Map<number, LiveVehicle>())
  const connected = ref(false)
  let offset = 0
  let pending: AdminEvent[] | null = []
  let loadId = 0
  const fresh = new Set<'missions' | 'vehicles'>()
  let drawTimer: ReturnType<typeof setTimeout> | undefined
  let live: Live | undefined
  let unwatch: (() => void) | undefined
  let timer: ReturnType<typeof setInterval> | undefined

  const serverNow = () => Date.now() + offset

  function apply(event: AdminEvent) {
    const changed = applyEvent({ missions: missions.value, vehicles: vehicles.value }, event)
    if (!changed) return
    fresh.add(changed)
    // Bei vielen Spielern kommen viele Meldungen je Sekunde, die Karte zeichnet sie gesammelt.
    drawTimer ??= setTimeout(draw, 200)
  }

  function draw() {
    drawTimer = undefined
    if (fresh.has('missions')) triggerRef(missions)
    if (fresh.has('vehicles')) triggerRef(vehicles)
    fresh.clear()
  }

  async function load() {
    const id = ++loadId
    pending ??= []
    const asked = Date.now()
    const situation: Situation | undefined = await admin.attempt(adminApi.live)
    if (id !== loadId) return
    if (situation) {
      // Eine sehr langsame Antwort sagt nichts über die Uhrzeit, vielleicht hat das Gerät dazwischen geschlafen.
      if (!offset || Date.now() - asked < 5000) offset = new Date(situation.serverTime).getTime() - Date.now()
      missions.value = new Map(situation.missions.map((m) => [m.id, m]))
      vehicles.value = new Map(situation.vehicles.map((v) => [v.id, v]))
    }
    const events = pending ?? []
    pending = null
    events.forEach(apply)
  }

  onMounted(() => {
    void load()
    live = connectLive<AdminEvent>(['/topic/admin'], {
      connected: () => {
        connected.value = true
        // Das Abonnement wird erst kurz nach der Verbindung wirksam.
        setTimeout(() => void load(), 200)
      },
      disconnected: () => (connected.value = false),
      event: (event) => (pending ? pending.push(event) : apply(event)),
    })
    timer = setInterval(() => connected.value && void load(), RESYNC_MS)
    // Nach dem Sperren eines Tablets ist die alte Verbindung tot, auch wenn sie noch offen scheint.
    unwatch = watchSleep((asleep) => {
      if (asleep) live?.renew()
      void load()
    })
  })
  onBeforeUnmount(() => {
    loadId++
    clearInterval(timer)
    clearTimeout(drawTimer)
    live?.stop()
    unwatch?.()
  })

  return { missions, vehicles, connected, serverNow }
}
