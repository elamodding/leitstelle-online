import { defineStore } from 'pinia'
import { computed, ref, shallowRef, triggerRef } from 'vue'
import { api, ApiError } from './lib/api'
import { formatNumber } from './lib/format'
import { connectLive } from './lib/live'
import { poseAt } from './lib/route'
import { playAlert } from './lib/sound'
import type {
  AaoPreset,
  Building,
  BuildingType,
  LiveEvent,
  Mission,
  Profile,
  PublicConfig,
  RadioMessage,
  Snapshot,
  Training,
  Vehicle,
  VehicleRole,
  VehicleType,
} from './lib/types'

export interface Toast {
  id: number
  text: string
  kind: 'info' | 'error' | 'success'
}

type Dialog =
  | { kind: 'mission'; id: number }
  | { kind: 'building'; id: number }
  /** `from`: Wache, zu der es nach dem Schließen zurückgeht. */
  | { kind: 'vehicle'; id: number; from?: number }
  | { kind: 'aao' }
  | { kind: 'account' }
  | { kind: 'transport'; id: number; missionId?: number }
  | null

const RADIO_LIMIT = 50
const RESYNC_MS = 120_000
const OFFLINE_CHECK_MS = 10_000

/** Zentraler Spielzustand: Snapshot laden, danach Änderungen per WebSocket einarbeiten. */
export const useGame = defineStore('game', () => {
  const phase = ref<'loading' | 'login' | 'game' | 'maintenance' | 'offline'>('loading')
  const config = ref<PublicConfig>()
  const connected = ref(false)
  const me = ref<Profile>()
  const buildingTypes = ref<BuildingType[]>([])
  const vehicleTypes = ref<VehicleType[]>([])
  const vehicleRoles = ref<VehicleRole[]>([])
  const trainings = ref<Training[]>([])
  const aao = ref<AaoPreset[]>([])
  const limits = ref({ maxBase: 0, maxPerBuilding: 0, hireCost: 0, courseFactor: 1 })
  const buildings = shallowRef(new Map<number, Building>())
  const vehicles = shallowRef(new Map<number, Vehicle>())
  const missions = shallowRef(new Map<number, Mission>())
  const radio = ref<RadioMessage[]>([])
  const toasts = ref<Toast[]>([])
  const dialog = ref<Dialog>(null)
  /** Gebäudetyp, der gerade auf der Karte platziert wird. */
  const placing = ref<BuildingType | null>(null)
  /** Kartenmittelpunkt anfordern. `key` erlaubt wiederholtes Zentrieren auf dieselbe Stelle. */
  const focus = ref<{ lat: number; lon: number; zoom: number; key: number }>()
  const selectedVehicleId = ref<number>()
  const sound = ref(localStorage.getItem('sound') !== 'off')
  /** Serverzeit minus lokale Zeit. */
  const clockOffset = ref(0)
  const now = ref(Date.now())

  let disconnect: (() => void) | undefined
  let pending: LiveEvent[] | null = null
  let resyncTimer: ReturnType<typeof setInterval> | undefined
  let loadId = 0
  let lastLoad = 0
  let lastTransactionId = 0
  const finished = new Set<number>()

  setInterval(() => (now.value = serverNow()), 500)
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && phase.value === 'game' && connected.value) void loadSnapshot()
  })

  /** Krankenhäuser ohne Stellplätze zählen wie auf dem Server nicht mit. */
  const maxMissions = computed(() => {
    const stations = [...buildings.value.values()].filter((b) => b.slots > 0).length
    return stations ? limits.value.maxBase + limits.value.maxPerBuilding * stations : 0
  })
  const vehicleType = computed(() => new Map(vehicleTypes.value.map((t) => [t.id, t])))
  const buildingType = computed(() => new Map(buildingTypes.value.map((t) => [t.id, t])))

  function serverNow() {
    return Date.now() + clockOffset.value
  }

  function toast(text: string, kind: Toast['kind'] = 'info') {
    const id = Date.now() + Math.random()
    toasts.value.push({ id, text, kind })
    setTimeout(() => (toasts.value = toasts.value.filter((t) => t.id !== id)), 5000)
  }

  /** Führt eine Aktion aus und zeigt Fehler verständlich an. */
  async function attempt<T>(action: () => Promise<T>): Promise<T | undefined> {
    try {
      return await action()
    } catch (e) {
      if (!handleSessionError(e)) toast(e instanceof Error ? e.message : 'Unbekannter Fehler', 'error')
      return undefined
    }
  }

  function handleSessionError(e: unknown): boolean {
    if (!(e instanceof ApiError)) return false
    if (e.maintenance) {
      stop()
      phase.value = 'maintenance'
      return true
    }
    if (e.status === 401 && phase.value !== 'login') {
      stop()
      phase.value = 'login'
      return true
    }
    return false
  }

  /** Einstieg: prüft Server und Sitzung. */
  async function start() {
    try {
      config.value = await api.config()
      enter(await api.state())
    } catch (e) {
      if (!handleSessionError(e)) phase.value = 'offline'
    }
  }

  function enter(snapshot: Snapshot) {
    applySnapshot(snapshot)
    phase.value = 'game'
    disconnect?.()
    disconnect = connectLive({
      connected: () => {
        connected.value = true
        pending ??= []
        // Der Server registriert das Abonnement asynchron. Kurz warten, damit keine Änderung verloren geht.
        setTimeout(() => void loadSnapshot(), 200)
      },
      disconnected: () => {
        // Bei abgelaufener Sitzung oder Wartung schlägt auch die Abfrage fehl und führt zur passenden Ansicht.
        // Das gilt auch für jeden gescheiterten Neuaufbau, denn die Sitzung kann währenddessen ablaufen.
        if (connected.value || Date.now() - lastLoad > OFFLINE_CHECK_MS) void loadSnapshot()
        connected.value = false
      },
      event: receive,
    })
    clearInterval(resyncTimer)
    // Sicherheitsnetz gegen verlorene Nachrichten.
    resyncTimer = setInterval(() => connected.value && void loadSnapshot(), RESYNC_MS)
  }

  async function loadSnapshot() {
    const id = ++loadId
    lastLoad = Date.now()
    pending ??= []
    try {
      const snapshot = await api.state()
      // Eine neuere Abfrage läuft schon. Sie übernimmt auch die gesammelten Ereignisse.
      if (id !== loadId) return
      applySnapshot(snapshot)
    } catch (e) {
      handleSessionError(e)
    }
    if (id !== loadId) return
    const events = pending ?? []
    pending = null
    events.forEach(apply)
  }

  function applySnapshot(s: Snapshot) {
    clockOffset.value = new Date(s.serverTime).getTime() - Date.now()
    now.value = serverNow()
    me.value = s.me
    buildingTypes.value = s.buildingTypes
    vehicleTypes.value = s.vehicleTypes
    vehicleRoles.value = s.vehicleRoles
    trainings.value = s.trainings
    aao.value = s.aao
    limits.value = s.limits
    buildings.value = new Map(s.buildings.map((b) => [b.id, b]))
    vehicles.value = new Map(s.vehicles.map((v) => [v.id, v]))
    missions.value = new Map(s.missions.map((m) => [m.id, m]))
    radio.value = s.radio
    if (dialog.value?.kind === 'mission' && !missions.value.has(dialog.value.id)) dialog.value = null
  }

  function receive(event: LiveEvent) {
    if (pending) pending.push(event)
    else apply(event)
  }

  function apply(event: LiveEvent) {
    switch (event.type) {
      case 'mission.created':
        if (putNewer(missions, event.data) && !finished.has(event.data.id) && sound.value) playAlert()
        break
      case 'mission.updated':
        if (!finished.has(event.data.id)) {
          const before = missions.value.get(event.data.id)?.keyword
          if (putNewer(missions, event.data) && before && before !== event.data.keyword) {
            toast(`Lage verschärft: ${event.data.keyword}, ${event.data.address}`, 'error')
            if (sound.value) playAlert()
          }
        }
        break
      case 'mission.finished': {
        const { id, success, credits } = event.data
        const mission = missions.value.get(id)
        finished.add(id)
        if (mission) {
          missions.value.delete(id)
          triggerRef(missions)
          toast(
            success ? `${mission.keyword}: +${formatNumber(credits)} Credits` : `${mission.keyword} ist abgelaufen`,
            success ? 'success' : 'info',
          )
        }
        if (dialog.value?.kind === 'mission' && dialog.value.id === id) dialog.value = null
        break
      }
      case 'vehicle.status':
      case 'vehicle.route':
        putNewer(vehicles, event.data)
        break
      case 'building.updated':
        buildings.value.set(event.data.id, event.data)
        triggerRef(buildings)
        break
      case 'radio.message':
        if (event.data.handled) {
          radio.value = radio.value.filter((r) => r.id !== event.data.id)
        } else if (!radio.value.some((r) => r.id === event.data.id)) {
          const list = [event.data, ...radio.value].sort((a, b) => b.id - a.id)
          // Offene Sprechwünsche bleiben stehen, auch wenn viele neue Meldungen kommen.
          radio.value = list.filter((r, i) => i < RADIO_LIMIT || r.status === 5)
        }
        break
      case 'credits.changed':
        // Zwei fast gleichzeitige Buchungen können in falscher Reihenfolge ankommen.
        if (me.value && event.data.transactionId > lastTransactionId) {
          lastTransactionId = event.data.transactionId
          me.value = { ...me.value, credits: event.data.credits }
        }
        break
      case 'course.finished':
        toast(`Lehrgang ${event.data.training} beendet, Teilnehmer: ${event.data.participants}`, 'success')
        break
      case 'aao.updated':
        aao.value = event.data
        break
      case 'me.updated':
        me.value = event.data
        break
      case 'maintenance':
        // Teammitglieder bleiben im Spiel. Für alle anderen antwortet der Server mit 503.
        if (event.data.enabled) void loadSnapshot()
        break
    }
  }

  /** Übernimmt einen Datensatz nur, wenn er nicht älter ist als der vorhandene. */
  function putNewer<T extends { id: number; version: number }>(target: { value: Map<number, T> }, item: T): boolean {
    const old = target.value.get(item.id)
    if (old && old.version > item.version) return false
    target.value.set(item.id, item)
    triggerRef(target as Parameters<typeof triggerRef>[0])
    return true
  }

  /** Beendet Verbindung und Abfragen. Eine noch laufende Abfrage wird durch die neue ID verworfen. */
  function stop() {
    loadId++
    pending = null
    lastTransactionId = 0
    clearInterval(resyncTimer)
    disconnect?.()
    disconnect = undefined
    connected.value = false
    dialog.value = null
    placing.value = null
    selectedVehicleId.value = undefined
  }

  async function logout() {
    await attempt(() => api.logout())
    stop()
    phase.value = 'login'
  }

  async function cycleSpeed() {
    if (!me.value) return
    const next = { 1: 2, 2: 0, 0: 1 }[me.value.gameSpeed] ?? 1
    const profile = await attempt(() => api.setSpeed(next))
    if (profile) me.value = profile
  }

  function toggleSound() {
    sound.value = !sound.value
    localStorage.setItem('sound', sound.value ? 'on' : 'off')
    if (sound.value) playAlert()
  }

  /** Öffnet den Sprechwunsch. Aus dem Einsatzfenster heraus geht es danach dorthin zurück. */
  function openTransport(vehicleId: number) {
    dialog.value = {
      kind: 'transport',
      id: vehicleId,
      missionId: dialog.value?.kind === 'mission' ? dialog.value.id : undefined,
    }
  }

  /** Schließt die Fahrzeugdetails. Aus der Wache heraus geht es dorthin zurück. */
  function closeVehicle() {
    if (dialog.value?.kind !== 'vehicle') return
    const { from } = dialog.value
    dialog.value = from === undefined ? null : { kind: 'building', id: from }
  }

  function closeTransport() {
    if (dialog.value?.kind !== 'transport') return
    const { missionId } = dialog.value
    dialog.value = missionId !== undefined && missions.value.has(missionId) ? { kind: 'mission', id: missionId } : null
  }

  /** Zentriert die Karte auf die aktuelle Position und zeigt die Route. */
  function locate(vehicle: Vehicle) {
    const position = vehicle.route && vehicle.departAt
      ? poseAt(vehicle.route, serverNow() - new Date(vehicle.departAt).getTime())
      : vehicle
    selectedVehicleId.value = vehicle.id
    focusOn(position.lat, position.lon)
  }

  function focusOn(lat: number, lon: number, zoom = 15) {
    focus.value = { lat, lon, zoom, key: Date.now() }
  }

  return {
    phase, config, connected, me, buildingTypes, vehicleTypes, buildings, vehicles, missions, radio, toasts, dialog,
    placing, focus, selectedVehicleId, sound, now, maxMissions, vehicleType, buildingType,
    serverNow, toast, attempt, start, logout, cycleSpeed, toggleSound, focusOn, locate,
    openTransport, closeTransport, closeVehicle, apply, vehicleRoles, trainings, aao, limits,
  }
})
