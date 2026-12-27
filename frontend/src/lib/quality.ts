import { computed, ref, watch } from 'vue'

/** Wie aufwendig das Spiel zeichnet, je Gerät. */
export type Quality = 'high' | 'medium' | 'low'
export const QUALITIES: { key: Quality; name: string; text: string }[] = [
  { key: 'high', name: 'Hoch', text: 'Alles an: fließende Bewegung, Schatten, blinkendes Blaulicht, Schnee und Feuerwerk.' },
  { key: 'medium', name: 'Mittel', text: 'Fahrzeuge bewegen sich mit bis zu 30 Bildern je Sekunde. Ohne Schatten auf der Karte, ohne Schnee und Feuerwerk.' },
  { key: 'low', name: 'Sparsam', text: 'Fahrzeuge bewegen sich mit bis zu 12 Bildern je Sekunde, das Blaulicht leuchtet ruhig. Keine Animationen, Schatten und Feiertagsdeko.' },
]
export const nameOf = (quality: Quality) => QUALITIES.find((q) => q.key === quality)!.name

/** Mindestens so viel Zeit liegt zwischen zwei Bildern der Karte. Etwas weniger als rechnerisch, sonst fiele bei 60 Hz jedes zweite Bild zusätzlich aus. */
const GAP_MS: Record<Quality, number> = { high: 0, medium: 28, low: 78 }

const STORE = 'quality'
const known = (value: string | null): Quality => QUALITIES.find((q) => q.key === value)?.key ?? 'high'
/** Was eingestellt ist. Eine Messung zeichnet kurz mit allem, ohne daran etwas zu ändern. */
export const chosenQuality = ref<Quality>(known(localStorage.getItem(STORE)))
export const testing = ref(false)
export const quality = computed<Quality>(() => (testing.value ? 'high' : chosenQuality.value))
export const frameGap = computed(() => GAP_MS[quality.value])
/** Schnee, Feuerwerk und Ähnliches kosten auf der ganzen Seite in jedem Bild Zeit. */
export const showsFalling = computed(() => quality.value === 'high')
export const showsTrim = computed(() => quality.value !== 'low')

/** Empfehlung aus dem laufenden Spiel, solange der Spieler nichts dazu gesagt hat. */
export const advice = ref<Quality>()

/** Vor dem ersten Bild und nach jeder Änderung, das Stylesheet richtet sich danach. */
export function applyQuality() {
  document.documentElement.dataset.quality = quality.value
}
watch(quality, applyQuality, { flush: 'sync' })
export function setQuality(value: Quality) {
  localStorage.setItem(STORE, value)
  chosenQuality.value = value
  advice.value = undefined
}
/** Auch das zweite Fenster stellt sofort um. */
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key === STORE) chosenQuality.value = known(event.newValue)
  })
}

/** Gemessene Bilder je Sekunde. `capped`: Mehr lässt das Gerät gar nicht zu, etwa ein Handy im Energiesparmodus, dafür kommen sie gleichmäßig. */
export interface Speed { fps: number; capped: boolean }
/** Darunter ruckelt es sichtbar. */
const SMOOTH = 40
/** Wer schon auf „Mittel“ ist, sieht ohnehin höchstens 30 Bilder. */
const SMOOTH_MEDIUM = 24
/** Darunter ist das Spiel mit voller Grafik kaum noch zu bedienen. */
const POOR = 20
/** Was die Messung empfiehlt, gemessen bei `at`. */
export function recommend({ fps, capped }: Speed, at: Quality): Quality {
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
/** So viele Messungen hintereinander müssen schlecht sein. Ein kurzer Hänger beim Laden zählt nicht. */
const POOR_SAMPLES = 3
/** Beobachtet das Spiel nebenbei. Gibt eine Funktion zum Aufhören zurück. */
export function watchSpeed(): () => void {
  let poor = 0
  let timer = setTimeout(look, PAUSE_MS)
  let over = false
  async function look() {
    if (localStorage.getItem(QUIET) !== 'off' && !advice.value && !testing.value && quality.value !== 'low') {
      const at = quality.value
      const speed = await measure(SAMPLE_MS)
      if (over) return
      if (speed && !testing.value && at === quality.value) {
        const better = recommend(speed, at)
        poor = better === at ? 0 : poor + 1
        if (poor >= POOR_SAMPLES) {
          advice.value = better
          poor = 0
        }
      }
    }
    if (!over) timer = setTimeout(look, PAUSE_MS)
  }
  return () => {
    over = true
    clearTimeout(timer)
  }
}
