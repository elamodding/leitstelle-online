import { defineStore } from 'pinia'
import { computed, onScopeDispose, ref, watch } from 'vue'
import { useGame, type Placing } from './game'
import { useGuide } from './guide'
import { viewedPlayer } from './lib/api'
import { fullOn, otherScreen, partsOf, secondAddress, secondMode, secondRole, setSecondMode, type SecondView } from './lib/second'

type Focus = { lat: number; lon: number; zoom: number; key: number; pin?: string }
type Message = { from: 'main' | SecondView; user: number } & (
  | { kind: 'here' | 'bye' | 'close' }
  | { kind: 'show'; focus?: Focus; vehicleId?: number }
  | { kind: 'place'; placing: Placing }
  | { kind: 'zoom'; step: number }
)

const BEAT_MS = 2000
/** So lange darf das andere Fenster schweigen. Browser bremsen verdeckte Fenster auf eine Meldung je Minute. */
const SILENCE_MS = 70_000

/**
 * Zweites Fenster für einen zweiten Monitor. Eines zeigt die Karte, das andere die Listen.
 * Beide sind eigenständig mit dem Server verbunden, untereinander reichen sie nur weiter, was auf der Karte geschehen soll.
 */
export const useSecond = defineStore('second', () => {
  const game = useGame()
  const guide = useGuide()
  const available = !viewedPlayer && typeof BroadcastChannel !== 'undefined'
  const channel = available ? new BroadcastChannel('leitstelle-fenster') : undefined
  const own: Message['from'] = secondRole ?? 'main'
  const other = ref<'main' | SecondView>()
  let heard = 0
  let popup: Window | null = null

  /** Die Einführung zeigt auf alles in einem Fenster. */
  const split = computed((): SecondView | undefined => {
    const now = other.value
    return guide.running || guide.lesson || now === 'main' ? undefined : now
  })
  const parts = computed(() => partsOf(secondRole, split.value))
  /** Das zweite Fenster steht allein da. */
  const orphan = ref(false)

  function send(message: { kind: 'here' | 'bye' | 'close' } | { kind: 'show'; focus?: Focus; vehicleId?: number } | { kind: 'place'; placing: Placing } | { kind: 'zoom'; step: number }) {
    if (!game.me) return
    // Vues Stellvertreter-Objekte lassen sich nicht verschicken, eine schlichte Kopie schon.
    channel?.postMessage(JSON.parse(JSON.stringify({ ...message, from: own, user: game.me.id })))
  }
  /** Zwei Hauptfenster haben nichts miteinander zu tun. */
  const partner = (from: Message['from']) => (from === 'main') !== (own === 'main')
  if (channel) channel.onmessage = ({ data }: MessageEvent<Message>) => {
    if (!partner(data.from) || data.user !== game.me?.id) return
    if (data.kind === 'bye') {
      other.value = undefined
      heard = 0
      return
    }
    if (data.kind === 'close') {
      if (secondRole) window.close()
      return
    }
    const fresh = other.value !== data.from
    other.value = data.from
    heard = Date.now()
    orphan.value = false
    if (fresh) send({ kind: 'here' })
    if (data.kind === 'show' && parts.value.map) {
      if (data.vehicleId !== undefined) game.selectedVehicleId = data.vehicleId
      if (data.focus) game.focus = data.focus
    }
    if (data.kind === 'zoom' && parts.value.map) game.mapZoom = { step: data.step, key: Date.now() }
    if (data.kind === 'place' && parts.value.map) {
      game.dialog = null
      game.placing = data.placing
    }
  }
  let alone = 0
  const timer = setInterval(() => {
    send({ kind: 'here' })
    const closed = !!popup?.closed
    if (other.value && (closed || Date.now() - heard > SILENCE_MS)) other.value = undefined
    // Danach kann es auf anderem Weg wieder aufgehen.
    if (closed) popup = null
    // Beim Neuladen ist das Hauptfenster nur kurz weg.
    alone = other.value ? 0 : alone + 1
    orphan.value = !!secondRole && alone > 4
  }, BEAT_MS)
  const leave = () => send({ kind: 'bye' })
  window.addEventListener('pagehide', leave)
  watch(() => game.me?.id, () => send({ kind: 'here' }), { immediate: true })
  onScopeDispose(() => {
    clearInterval(timer)
    window.removeEventListener('pagehide', leave)
    channel?.close()
  })

  // Ohne eigene Karte übernimmt das andere Fenster.
  watch(() => game.focus, (focus) => {
    if (focus && !parts.value.map && other.value) send({ kind: 'show', focus, vehicleId: game.selectedVehicleId })
  })
  watch(() => game.placing, (placing) => {
    // Ein vorgemerkter Bauplatz steht schon fest und braucht keine Karte.
    if (!placing || parts.value.map || placing.kind === 'building' && placing.site) return
    if (!other.value) return
    send({ kind: 'place', placing })
    game.placing = null
    game.toast('Weiter geht es auf der Karte im anderen Fenster')
  }, { flush: 'sync' })

  /** Zoomt die Karte, auch wenn sie im anderen Fenster liegt. */
  function zoom(step: number) {
    if (parts.value.map) game.mapZoom = { step, key: Date.now() }
    else send({ kind: 'zoom', step })
  }

  /** Öffnet das Fenster gleich auf dem anderen Monitor, wenn der Browser ihn verrät. Sonst zieht man es selbst hinüber. */
  async function open() {
    const view = secondMode.value === 'off' ? 'map' : secondMode.value
    if (secondMode.value === 'off') setSecondMode(view)
    const show = (features: string) => window.open(secondAddress(view), 'leitstelle-zweites-fenster', features)
    const screen = await otherScreen()
    // Während der Browser noch gefragt hat, kann die Auswahl eine andere geworden sein.
    if (secondMode.value !== view) return
    popup = show(screen ? fullOn(screen) : 'popup,width=1280,height=860')
    if (!popup) {
      game.toast('Dein Browser hat das zweite Fenster blockiert. Erlaube für diese Seite Pop-ups und drücke noch einmal auf „Zweites Fenster“.', 'error')
      return
    }
    popup.focus()
    if (guide.running || guide.lesson) game.toast('Während der Einführung zeigt dieses Fenster weiter alles. Danach teilen sich beide auf.')
    else if (!screen) game.toast('Zieh das neue Fenster auf deinen zweiten Monitor.')
  }
  function close() {
    // Nach einem Neuladen kennt dieses Fenster das andere nur noch über den Kanal.
    send({ kind: 'close' })
    popup?.close()
    popup = null
  }
  return { available, parts, orphan, other, zoom, open, close }
})
