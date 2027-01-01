import { defineStore } from 'pinia'
import { computed, onScopeDispose, ref, watch } from 'vue'
import { useFriends } from './friends'
import { useGame, type Dialog } from './game'
import { useBank, useClinics, usePlans } from './lists'
import { api, viewedPlayer } from './lib/api'
import { isRinging, isUnanswered } from './lib/call'
import { deckTab, missionDesk, type DeckCode, type DeckState, type DeckView } from './lib/deck'
import { secondRole } from './lib/second'
import { volumes } from './lib/sound'
import { MAX_VOLUME } from './lib/volume'
import { useMissionList } from './missionList'
import { useQuests } from './quests'
import { useSecond } from './second'

/** So oft meldet sich das Fenster, auch wenn sich nichts ändert. */
const BEAT_MS = 45_000
/** Mehrere Änderungen kurz nacheinander gehen zusammen hinaus. */
const GATHER_MS = 250

/** Stream Deck: verbundene Geräte, und was ihre Tasten in diesem Fenster auslösen. */
export const useDeck = defineStore('deck', () => {
  const game = useGame()
  const list = useMissionList()
  const second = useSecond()
  const quests = useQuests()
  const friends = useFriends()
  const bank = useBank()
  const clinics = useClinics()
  const plans = usePlans()

  /** Eine temporäre Sitzung und die Leseansicht gehören nicht zum eigenen Stream Deck. */
  const allowed = computed(() => !viewedPlayer && !secondRole && !!game.me && !game.me.session)
  const available = computed(() => allowed.value && game.has('streamDeck'))
  const state = ref<DeckState>()
  const code = ref<DeckCode>()

  async function load() {
    const user = game.me?.id
    if (!allowed.value) return
    const next = await api.deck().catch(() => undefined)
    if (next && user === game.me?.id) state.value = next
  }
  watch([available, () => game.me?.id, () => game.deckVersion, () => game.connected], ([, id], [, before]) => {
    if (id !== before) state.value = code.value = undefined
    void load()
  }, { immediate: true })
  watch(() => state.value?.devices.length ?? 0, (now, before) => {
    if (now > before && code.value) {
      code.value = undefined
      game.toast('Dein Stream Deck ist verbunden', 'success')
    }
  })
  async function fetchCode() {
    const next = await game.attempt(() => api.deckCode())
    if (next) code.value = next
  }
  async function remove(id: number) {
    const next = await game.attempt(() => api.removeDeck(id))
    if (next) state.value = next
  }

  // Meldet, was dieses Fenster zeigt. Ohne verbundenes Gerät braucht das niemand.
  const connected = computed(() => available.value && !!state.value?.devices.length)
  const missionId = computed(() => (game.dialog?.kind === 'mission' ? game.dialog.id : undefined))
  const view = computed((): Omit<DeckView, 'idle'> => ({
    // Solange der Notruf noch klingelt, gibt es im Einsatz nichts zu drücken.
    mission: missionDesk.value && missionId.value,
    keyword: missionId.value === undefined ? undefined : game.missions.get(missionId.value)?.keyword.slice(0, 200),
    selected: missionDesk.value?.selected ?? 0,
    missing: missionDesk.value?.missing ?? 0,
    open: list.all.length,
    lacking: list.counts.open + list.counts.short,
    muted: volumes.master === 0,
    volume: volumes.master,
  }))
  let timer: ReturnType<typeof setTimeout> | undefined
  /** Zuletzt benutzt. Ein im Hintergrund geöffnetes Fenster kommt hinter allen anderen. */
  let usedAt = document.hasFocus() ? Date.now() : Date.now() - 86_400_000
  async function report() {
    clearTimeout(timer)
    timer = undefined
    if (!connected.value) return
    if (document.hasFocus()) usedAt = Date.now()
    await api.showDeck(deckTab, { ...view.value, idle: Math.max(0, Date.now() - usedAt) }).catch(() => undefined)
  }
  const soon = () => void (timer ??= setTimeout(() => void report(), GATHER_MS))
  // Nach einem Neustart kennt der Server das Fenster nicht mehr, deshalb auch bei jeder neuen Verbindung.
  watch(() => connected.value && game.connected && JSON.stringify(view.value), soon, { immediate: true })
  const beat = setInterval(soon, BEAT_MS)
  const use = () => {
    usedAt = Date.now()
    soon()
  }
  const leave = () => {
    if (connected.value) void api.hideDeck(deckTab).catch(() => undefined)
  }
  window.addEventListener('focus', use)
  window.addEventListener('blur', use)
  window.addEventListener('pageshow', soon)
  window.addEventListener('pagehide', leave)
  onScopeDispose(() => {
    clearInterval(beat)
    clearTimeout(timer)
    window.removeEventListener('focus', use)
    window.removeEventListener('blur', use)
    window.removeEventListener('pageshow', soon)
    window.removeEventListener('pagehide', leave)
    leave()
  })

  const no = (text: string) => game.toast(text, 'error')
  const openMission = (id: number | undefined, otherwise: string) => (id === undefined ? game.toast(otherwise) : void (game.dialog = { kind: 'mission', id }))

  async function answerCall() {
    const waiting = [...game.missions.values()].filter(isRinging).sort((a, b) => Number(a.call?.answered) - Number(b.call?.answered) || a.id - b.id)
    // Wer schon im Gespräch ist, will zum nächsten.
    const mission = waiting.find((m) => isUnanswered(m) && m.id !== missionId.value) ?? waiting.find((m) => m.id !== missionId.value) ?? waiting[0]
    if (!mission) return game.toast('Gerade wartet kein Notruf.')
    if (!mission.call?.answered) {
      game.pickUp(mission.id)
      await game.attempt(() => api.answerCall(mission.id))
    }
    if (game.missions.has(mission.id)) game.dialog = { kind: 'mission', id: mission.id }
  }
  async function answerCrew() {
    const call = game.crewCall
    if (call?.state !== 'RINGING' && call?.state !== 'ACTIVE') return game.toast('Gerade ruft keine Besatzung an.')
    if (call.state === 'RINGING') {
      game.readyToTalk()
      const answered = await game.attempt(() => api.answerCrew(call.id))
      if (!answered) return
      game.adoptCrewCall(answered)
    }
    if (game.crewCall) game.dialog = { kind: 'crewCall' }
  }

  /** Meldungen, die gerade beantwortet werden. Schnell noch einmal gedrückt geht es mit der nächsten weiter. */
  const answering = new Set<number>()
  /** Der älteste offene Sprechwunsch. {@code nearest}: Transporte gehen gleich zum nächsten Ziel mit Platz, das die Fachabteilung hat. */
  async function answerRadio(nearest: boolean) {
    const waiting = game.radio.filter((m) => m.status === 5 && !m.handled && game.isMine(m) && !answering.has(m.id) && (!!m.request || (game.findVehicle(m.vehicleId)?.status ?? 0) !== 6)).reverse()
    const oldest = waiting[0]
    if (!oldest) return game.toast('Gerade gibt es keinen Sprechwunsch.')
    if (!nearest && !oldest.request) return game.openTransport(oldest.vehicleId)
    for (const message of waiting) {
      if (answering.has(message.id)) continue
      answering.add(message.id)
      try {
        if (message.request) return await game.answerReport(message)
        if (await transportNearest(message.vehicleId)) return
      } finally {
        answering.delete(message.id)
      }
    }
    // Passt nirgends etwas, entscheidet der Spieler selbst.
    game.openTransport(oldest.vehicleId)
  }
  /** false, wenn kein Ziel passt. */
  async function transportNearest(vehicleId: number) {
    const options = await game.attempt(() => api.transportOptions(vehicleId))
    const target = options?.destinations.find((d) => d.free > 0 && d.seconds !== undefined && d.seconds !== null && d.suitable && !d.far)
    if (!target) return !options
    // In die Zwangsbelegung geht es nur von allein, wenn sonst nirgends Platz ist.
    if (target.closure && options!.destinations.some((d) => !d.closure && d.free > 0 && d.seconds != null && d.suitable)) return false
    if (await game.attempt(() => api.transport(vehicleId, target.buildingId, !!target.closure).then(() => true))) game.toast(`${game.findVehicle(vehicleId)?.callsign ?? 'Fahrzeug'} fährt zu: ${target.name}`, 'success')
    return true
  }

  const own = () => !game.me?.session
  /** Fenster, die eine Taste öffnen kann. Die Bedingungen sind dieselben wie in der Leiste links. */
  const WINDOWS: Record<string, { dialog: Dialog; ready?: () => boolean }> = {
    possible: { dialog: { kind: 'possible' } },
    plans: { dialog: { kind: 'plans' }, ready: () => plans.available },
    patrols: { dialog: { kind: 'plan' }, ready: () => game.has('patrols') || game.has('checkpoints') || game.has('exercises') },
    aao: { dialog: { kind: 'aao' } },
    staffing: { dialog: { kind: 'staffing' }, ready: () => game.buildings.size > 0 },
    centers: { dialog: { kind: 'centers' }, ready: () => [...game.buildings.values()].some((b) => b.control && b.userId === game.me?.id) },
    clinics: { dialog: { kind: 'clinics' }, ready: () => clinics.available && [...game.buildings.values()].some((b) => b.beds > 0) },
    bank: { dialog: { kind: 'bank' }, ready: () => bank.available },
    statistics: { dialog: { kind: 'statistics' } },
    quests: { dialog: { kind: 'quests' }, ready: () => quests.available },
    rewards: { dialog: { kind: 'rewards' }, ready: () => game.has('dailyRewards') || game.world.rewards.specials.length > 0 },
    boosters: { dialog: { kind: 'boosters' }, ready: () => game.world.rewards.boostersEnabled },
    alliance: { dialog: { kind: 'alliance' }, ready: () => !game.me?.social },
    inbox: { dialog: { kind: 'inbox' } },
    friends: { dialog: { kind: 'friends' }, ready: () => friends.available },
    online: { dialog: { kind: 'statistics', tab: 'online' }, ready: () => game.has('onlineList') },
    help: { dialog: { kind: 'help', tab: 'news' } },
    settings: { dialog: { kind: 'settings' } },
  }
  function openWindow(key: string) {
    const window = WINDOWS[key]
    if (!window) return
    if (!own() || window.ready?.() === false) return game.toast('Dieses Fenster gibt es bei dir zurzeit nicht.')
    // Zweimal gedrückt schließt es wieder.
    game.dialog = JSON.stringify(game.dialog) === JSON.stringify(window.dialog) ? null : window.dialog
  }

  let before = 100
  function mute() {
    if (volumes.master > 0) before = volumes.master
    volumes.master = volumes.master > 0 ? 0 : before
  }
  const number = (value: string) => (/^-?\d{1,18}$/.test(value) ? Number(value) : undefined)

  function onMission(action: string, value: string) {
    const desk = missionDesk.value
    if (!desk) return no('Öffne zuerst einen Einsatz.')
    if (action === 'suitable') desk.suitable()
    else if (action === 'preset') desk.preset(number(value) ?? 0)
    else if (action === 'alarm') desk.alarm(false)
    else if (action === 'alarmNext') desk.alarm(true)
    else if (action === 'share') desk.share()
    else if (action === 'recall') desk.recall()
  }

  /** Führt einen Tastendruck aus. Unbekanntes, etwa von einem neueren Plugin, bleibt ohne Wirkung. */
  function run(action: string, value: string) {
    // Beim Einrichten gibt es noch nichts zu bedienen.
    if (!available.value || !game.me || game.me.settings.setup) return
    const current = missionId.value ?? 0
    const id = number(value)
    switch (action) {
      case 'mission.open': return openMission(list.nextOpen(current), current ? 'Kein weiterer offener Einsatz.' : 'Gerade braucht kein Einsatz etwas von dir.')
      case 'mission.next': return openMission(list.neighbour(current, 1) ?? (current ? undefined : list.visible[0]?.id), 'Es gibt keinen weiteren Einsatz.')
      case 'mission.previous': return openMission(list.neighbour(current, -1) ?? (current ? undefined : list.visible[0]?.id), 'Es gibt keinen weiteren Einsatz.')
      case 'mission.show': {
        const mission = game.missions.get(current)
        if (!mission) return no('Öffne zuerst einen Einsatz.')
        game.dialog = null
        return game.focusOn(mission.lat, mission.lon)
      }
      case 'call.answer': return void answerCall()
      case 'crew.answer': return void answerCrew()
      case 'radio.open': return void answerRadio(false)
      case 'radio.nearest': return void answerRadio(true)
      case 'vehicle.open': return id !== undefined && game.vehicles.has(id) ? void (game.dialog = { kind: 'vehicle', id }) : no('Dieses Fahrzeug gibt es nicht mehr.')
      case 'vehicle.show': {
        const vehicle = game.vehicles.get(id ?? 0)
        if (!vehicle) return no('Dieses Fahrzeug gibt es nicht mehr.')
        game.dialog = null
        return game.locate(vehicle)
      }
      case 'window.open': return openWindow(value)
      case 'window.close': return void (game.dialog = null)
      case 'sound.mute': return mute()
      case 'sound.step': return void (volumes.master = Math.min(MAX_VOLUME, Math.max(0, volumes.master + (id ?? 0))))
      case 'map.zoom': return second.zoom(Math.max(-4, Math.min(4, id ?? 0)))
      default: if (action.startsWith('mission.')) onMission(action.slice('mission.'.length), value)
    }
  }
  watch(() => game.deckCommand, (command) => {
    if (command?.tab === deckTab) run(command.action, command.value)
  }, { flush: 'sync' })

  return { available, state, code, load, fetchCode, remove, run }
})
