import { computed, ref, watch } from 'vue'

/** Wie aufwendig das Spiel zeichnet, je Gerät. */
export type Quality = 'high' | 'medium' | 'low' | 'minimal'
export const QUALITIES: { key: Quality; name: string; text: string }[] = [
  { key: 'high', name: 'Hoch', text: 'Alles an: fließende Bewegung, Schatten, blinkendes Blaulicht, Schnee und Feuerwerk.' },
  { key: 'medium', name: 'Mittel', text: 'Fahrzeuge bewegen sich mit bis zu 30 Bildern je Sekunde. Ohne Schatten auf der Karte, ohne Schnee und Feuerwerk. Viele Fahrzeuge werden nur weit herausgezoomt zu Punkten, sonst erst ab etwa 1.200 im Bild.' },
  { key: 'low', name: 'Sparsam', text: 'Fahrzeuge bewegen sich mit bis zu 12 Bildern je Sekunde, das Blaulicht leuchtet ruhig. Keine Animationen, Schatten und Feiertagsdeko. Weit herausgezoomt werden Fahrzeuge bald zu Punkten, sonst erst ab etwa 500 im Bild.' },
  { key: 'minimal', name: 'Minimal', text: 'Für sehr alte Geräte: Alle Fahrzeuge sind Punkte in der Farbe ihrer Organisation und rücken viermal je Sekunde weiter.' },
]
export const nameOf = (quality: Quality) => QUALITIES.find((q) => q.key === quality)!.name

/** Mindestens so viel Zeit liegt zwischen zwei Bildern der Karte. Etwas weniger als rechnerisch, sonst fiele bei 60 Hz jedes zweite Bild zusätzlich aus. */
const GAP_MS: Record<Quality, number> = { high: 9, medium: 28, low: 78, minimal: 240 }
/** Sind mehr Fahrzeuge im Bild, zeichnet die Karte sie als Punkte. Ein Bild kostet kaum mehr Zeit als ein Punkt, zu erkennen wäre in so einem Gedränge aber nichts. */
const CROWD: Record<Quality, number> = { high: 2500, medium: 1200, low: 500, minimal: 0 }
/** Auf kleineren Zoomstufen stehen sie so dicht, dass ihr Blaulicht Wachen und Einsätze verdeckt. */
const WIDE_ZOOM = 12.5
const WIDE_CROWD: Record<Quality, number> = { high: 250, medium: 80, low: 30, minimal: 0 }

const STORE = 'quality'
/** In Tests gibt es keinen Browserspeicher. */
const stored = (key: string) => (typeof localStorage === 'undefined' ? null : localStorage.getItem(key))
/** Was das Spiel für dieses Gerät ermittelt hat, solange niemand selbst wählt. */
const AUTO = 'qualityAuto'
const known = (value: string | null): Quality | undefined => QUALITIES.find((q) => q.key === value)?.key
/** Womit ein Gerät anfängt, das noch nie gemessen wurde. @param memory Arbeitsspeicher in GB, soweit der Browser ihn nennt */
export function firstGuess(cores = 8, memory = 8): Quality {
  if (memory <= 2 || cores <= 2) return 'low'
  return memory <= 4 && cores <= 4 ? 'medium' : 'high'
}
const guess = () => (typeof navigator === 'undefined' ? 'high' : firstGuess(navigator.hardwareConcurrency, (navigator as { deviceMemory?: number }).deviceMemory))
const determined = () => known(stored(AUTO)) ?? guess()
/** Das Spiel wählt selbst und schaltet herunter, wenn es ruckelt. */
export const automatic = ref(!known(stored(STORE)))
/** Was eingestellt ist. Eine Messung zeichnet kurz mit allem, ohne daran etwas zu ändern. */
export const chosenQuality = ref<Quality>(known(stored(STORE)) ?? determined())
export const testing = ref(false)
export const quality = computed<Quality>(() => (testing.value ? 'high' : chosenQuality.value))
export const frameGap = computed(() => GAP_MS[quality.value])
/**
 * Zeichnet die Karte jetzt? Neues wartet nicht auf das nächste gedrosselte Bild. Mehr als rund 110 Bilder je Sekunde zeichnet sie aber
 * nie: Ein Bildschirm mit 240 Hz bekäme sonst dreimal so viel Arbeit, ohne dass jemand einen Unterschied sieht.
 */
export const isDue = (passed: number, gap: number, fresh: boolean) => passed >= (fresh ? GAP_MS.high : gap)
/** Schnee, Feuerwerk und Ähnliches kosten auf der ganzen Seite in jedem Bild Zeit. */
export const showsFalling = computed(() => quality.value === 'high')
/** Schwaches Gerät: keine Animationen, seltener neu zeichnen. */
export const isLean = computed(() => quality.value === 'low' || quality.value === 'minimal')
export const showsTrim = computed(() => !isLean.value)
/** So viele Fahrzeuge zeichnet die Karte auf dieser Zoomstufe noch einzeln. */
export const crowdAt = (zoom: number) => (zoom < WIDE_ZOOM ? WIDE_CROWD : CROWD)[quality.value]

/** Empfehlung aus dem laufenden Spiel, solange der Spieler nichts dazu gesagt hat. */
export const advice = ref<Quality>()
/** Eben von selbst umgestellt, bis der Spieler den Hinweis schließt. */
export const lowered = ref<Quality>()

/** Vor dem ersten Bild und nach jeder Änderung, das Stylesheet richtet sich danach. */
export function applyQuality() {
  // „Minimal“ sieht im Stylesheet aus wie „Sparsam“.
  document.documentElement.dataset.quality = isLean.value ? 'low' : quality.value
}
watch(quality, applyQuality, { flush: 'sync' })
export function setQuality(value: Quality) {
  localStorage.setItem(STORE, value)
  automatic.value = false
  chosenQuality.value = value
  advice.value = undefined
  lowered.value = undefined
}
/** Ab jetzt entscheidet wieder das Spiel. */
export function setAutomatic() {
  localStorage.removeItem(STORE)
  localStorage.removeItem(AUTO)
  localStorage.removeItem(RETRY_AT)
  localStorage.removeItem(RETRY_DAYS)
  automatic.value = true
  chosenQuality.value = determined()
  advice.value = undefined
  lowered.value = undefined
}
function lower(value: Quality) {
  // Auf dieser Stufe hat es geruckelt. Nach jedem Mal wartet das Spiel länger, bis es sie wieder versucht.
  const days = Math.min(RETRY_MAX_DAYS, Number(localStorage.getItem(RETRY_DAYS)) * 2 || 1)
  localStorage.setItem(RETRY_DAYS, String(days))
  localStorage.setItem(RETRY_AT, String(Date.now() + days * DAY_MS))
  localStorage.setItem(AUTO, value)
  chosenQuality.value = value
  lowered.value = value
}

const RETRY_AT = 'qualityRetryAt'
const RETRY_DAYS = 'qualityRetryDays'
const RETRY_MAX_DAYS = 16
const DAY_MS = 24 * 3_600_000
/** Wer vor dieser Regel heruntergestuft wurde, wartet auch erst einen Tag. */
function retryAt(): number {
  if (!localStorage.getItem(RETRY_AT) && localStorage.getItem(AUTO)) localStorage.setItem(RETRY_AT, String(Date.now() + DAY_MS))
  return Number(localStorage.getItem(RETRY_AT))
}
/** Ab so vielen Bildern hat das Gerät Luft nach oben. */
const EASY = 50
/**
 * Die nächste Stufe hinauf, wenn alles flüssig läuft. Ein Ruckeln kann auch von einem Update oder einem anderen Programm kommen,
 * dann soll das Spiel nicht für immer auf der kleinen Stufe bleiben.
 *
 * @param top    höher geht es auf diesem Gerät nicht
 * @param retry  vorher versucht es das Spiel nicht
 */
export function raised({ fps }: Speed, at: Quality, top: Quality, retry: number, now: number): Quality | undefined {
  const step = QUALITIES.findIndex((q) => q.key === at)
  if (fps < EASY || step <= QUALITIES.findIndex((q) => q.key === top) || now < retry) return undefined
  return QUALITIES[step - 1]!.key
}
/** Auch das zweite Fenster stellt sofort um. */
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key !== STORE && event.key !== AUTO) return
    automatic.value = !known(stored(STORE))
    chosenQuality.value = known(stored(STORE)) ?? determined()
  })
}

/** Gemessene Bilder je Sekunde. `capped`: Mehr lässt das Gerät gar nicht zu, etwa ein Handy im Energiesparmodus, dafür kommen sie gleichmäßig. */
export interface Speed { fps: number; capped: boolean }
/** Darunter ruckelt es sichtbar. */
const SMOOTH = 40
/** Wer schon auf „Mittel“ ist, sieht ohnehin höchstens 30 Bilder. */
const SMOOTH_MEDIUM = 24
/** Reicht selbst „Sparsam“ nicht für so viele, bleibt noch „Minimal“. */
const SMOOTH_LOW = 14
/** Darunter ist das Spiel mit voller Grafik kaum noch zu bedienen. */
const POOR = 20
/** Was die Messung empfiehlt, gemessen bei `at`. */
export function recommend({ fps, capped }: Speed, at: Quality): Quality {
  if (at === 'minimal' || at === 'low') return capped || fps >= SMOOTH_LOW ? at : 'minimal'
  if (capped || fps >= (at === 'high' ? SMOOTH : SMOOTH_MEDIUM)) return at
  if (fps < POOR || at !== 'high') return 'low'
  return 'medium'
}

/** @param gaps Abstände zwischen den Bildern in Millisekunden */
export function speedOf(gaps: number[]): Speed {
  const sorted = [...gaps].sort((a, b) => a - b)
  const at = (share: number) => sorted[Math.floor((sorted.length - 1) * share)] ?? 0
  const sum = gaps.reduce((a, b) => a + b, 0)
  // Ein überlastetes Gerät schwankt, eine feste Grenze von 30 Bildern nicht.
  const capped = Math.abs(at(0.5) - 1000 / 30) < 2 && at(0.95) - at(0.05) < 6
  return { fps: sum ? (gaps.length * 1000) / sum : 0, capped }
}

/** Zählt die Bilder, die der Browser wirklich schafft. Verschwindet die Seite in dieser Zeit, ist die Messung nichts wert. */
export function measure(ms: number): Promise<Speed | undefined> {
  return new Promise((done) => {
    if (document.hidden) return done(undefined)
    const gaps: number[] = []
    let start = 0
    let last = 0
    let hidden = false
    const hide = () => (hidden = true)
    const finish = (speed?: Speed) => {
      document.removeEventListener('visibilitychange', hide)
      clearTimeout(limit)
      done(speed)
    }
    // Ohne Bilder käme nie ein Ergebnis.
    const limit = setTimeout(() => finish(), ms * 4)
    document.addEventListener('visibilitychange', hide)
    const next = (time: number) => {
      if (hidden) return finish()
      if (last) gaps.push(time - last)
      else start = time
      last = time
      if (time - start >= ms) return finish(speedOf(gaps))
      requestAnimationFrame(next)
    }
    requestAnimationFrame(next)
  })
}

/** Misst mit allem an. Danach gilt wieder, was eingestellt ist. */
export async function testDevice(ms = 4000): Promise<{ fps: number; quality: Quality } | undefined> {
  if (testing.value) return undefined
  testing.value = true
  try {
    // Kurz einschwingen lassen, das Umschalten selbst kostet auch Zeit.
    await new Promise((r) => setTimeout(r, 600))
    const speed = await measure(ms)
    return speed && { fps: Math.round(speed.fps), quality: recommend(speed, 'high') }
  } finally {
    testing.value = false
  }
}

const QUIET = 'qualityAdvice'
export function dismissAdvice() {
  localStorage.setItem(QUIET, 'off')
  advice.value = undefined
}
export function takeAdvice() {
  if (advice.value) setQuality(advice.value)
}

const SAMPLE_MS = 5000
const PAUSE_MS = 40_000
/** Nach dem Start und nach einer schlechten Messung schaut das Spiel früher wieder hin. */
const SOON_MS = 12_000
/** So viele Messungen hintereinander müssen schlecht sein. Ein kurzer Hänger beim Laden zählt nicht. */
const POOR_SAMPLES = 3
/** Wer die Grafik dem Spiel überlässt, soll nicht minutenlang warten. */
const POOR_AUTOMATIC = 2
/** Hinauf geht es erst, wenn es eine Weile flüssig läuft. */
const EASY_SAMPLES = 3
/** Beobachtet das Spiel nebenbei. Gibt eine Funktion zum Aufhören zurück. */
export function watchSpeed(): () => void {
  let poor = 0
  let easy = 0
  let timer = setTimeout(look, SOON_MS)
  let over = false
  async function look() {
    if ((automatic.value || localStorage.getItem(QUIET) !== 'off') && !advice.value && !testing.value && (automatic.value || quality.value !== 'minimal')) {
      const at = quality.value
      const speed = await measure(SAMPLE_MS)
      if (over) return
      if (speed && !testing.value && at === quality.value) {
        const better = recommend(speed, at)
        poor = better === at ? 0 : poor + 1
        if (poor >= (automatic.value ? POOR_AUTOMATIC : POOR_SAMPLES)) {
          if (automatic.value) lower(better)
          else advice.value = better
          poor = 0
        }
        const higher = automatic.value ? raised(speed, at, guess(), retryAt(), Date.now()) : undefined
        easy = higher ? easy + 1 : 0
        if (higher && easy >= EASY_SAMPLES) {
          localStorage.setItem(AUTO, higher)
          chosenQuality.value = higher
          lowered.value = undefined
          easy = 0
        }
      }
    }
    if (!over) timer = setTimeout(look, poor ? SOON_MS : PAUSE_MS)
  }
  return () => {
    over = true
    clearTimeout(timer)
  }
}
