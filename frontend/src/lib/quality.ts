import { computed, ref } from 'vue'

/** Wie aufwendig das Spiel zeichnet, je Gerät. */
export type Quality = 'high' | 'medium' | 'low'
export const QUALITIES: { key: Quality; name: string; text: string }[] = [
  { key: 'high', name: 'Hoch', text: 'Alles an: fließende Bewegung, Schatten, blinkendes Blaulicht, Schnee und Feuerwerk.' },
  { key: 'medium', name: 'Mittel', text: 'Fahrzeuge bewegen sich mit 30 Bildern je Sekunde. Ohne Schatten auf der Karte, ohne Schnee und Feuerwerk.' },
  { key: 'low', name: 'Sparsam', text: 'Fahrzeuge bewegen sich mit 12 Bildern je Sekunde, das Blaulicht leuchtet ruhig. Keine Animationen, Schatten und Feiertagsdeko.' },
]
export const nameOf = (quality: Quality) => QUALITIES.find((q) => q.key === quality)!.name

/** Mindestens so viel Zeit liegt zwischen zwei Bildern der Karte. Etwas weniger als rechnerisch, sonst fiele bei 60 Hz jedes zweite Bild zusätzlich aus. */
const GAP_MS: Record<Quality, number> = { high: 0, medium: 28, low: 78 }

const STORE = 'quality'
const known = (value: string | null): Quality => QUALITIES.find((q) => q.key === value)?.key ?? 'high'
export const quality = ref<Quality>(known(localStorage.getItem(STORE)))
export const frameGap = computed(() => GAP_MS[quality.value])
/** Schnee, Feuerwerk und Ähnliches kosten auf der ganzen Seite in jedem Bild Zeit. */
export const showsFalling = computed(() => quality.value === 'high')
export const showsTrim = computed(() => quality.value !== 'low')

/** Vor dem ersten Bild und nach jeder Änderung, das Stylesheet richtet sich danach. */
export function applyQuality(value: Quality = quality.value) {
  document.documentElement.dataset.quality = value
}
export function setQuality(value: Quality) {
  localStorage.setItem(STORE, value)
  quality.value = value
  applyQuality()
}

/** Darunter ruckelt es sichtbar, und darunter ist das Spiel kaum noch zu bedienen. */
const SMOOTH = 40
const POOR = 20
/** Was die gemessenen Bilder je Sekunde empfehlen, gemessen bei {@link at}. */
export function recommend(fps: number, at: Quality): Quality {
  if (fps >= SMOOTH) return at
  if (fps < POOR || at !== 'high') return 'low'
  return 'medium'
}

/** Zählt die Bilder, die der Browser wirklich schafft. Verschwindet die Seite in dieser Zeit, ist die Messung nichts wert. */
export function measure(ms: number): Promise<number | undefined> {
  return new Promise((done) => {
    if (document.hidden) return done(undefined)
    let frames = -1
    let start = 0
    let hidden = false
    const hide = () => (hidden = true)
    const finish = (fps?: number) => {
      document.removeEventListener('visibilitychange', hide)
      clearTimeout(limit)
      done(fps)
    }
    // Ohne Bilder käme nie ein Ergebnis.
    const limit = setTimeout(() => finish(), ms * 4)
    document.addEventListener('visibilitychange', hide)
    const next = (time: number) => {
      if (hidden) return finish()
      if (frames < 0) start = time
      frames++
      if (time - start >= ms) return finish((frames * 1000) / (time - start))
      requestAnimationFrame(next)
    }
    requestAnimationFrame(next)
  })
}

/** Misst mit allem an und stellt danach wieder her, was eingestellt war. */
export async function testDevice(ms = 4000): Promise<{ fps: number; quality: Quality } | undefined> {
  const before = quality.value
  quality.value = 'high'
  applyQuality()
  try {
    // Kurz einschwingen lassen, das Umschalten selbst kostet auch Zeit.
    await new Promise((r) => setTimeout(r, 600))
    const fps = await measure(ms)
    return fps === undefined ? undefined : { fps: Math.round(fps), quality: recommend(fps, 'high') }
  } finally {
    quality.value = before
    applyQuality()
  }
}

/** Empfehlung aus dem laufenden Spiel, solange der Spieler nichts dazu gesagt hat. */
export const advice = ref<Quality>()
const QUIET = 'qualityAdvice'
export function dismissAdvice() {
  localStorage.setItem(QUIET, 'off')
  advice.value = undefined
}
export function takeAdvice() {
  if (advice.value) setQuality(advice.value)
  advice.value = undefined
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
    if (localStorage.getItem(QUIET) !== 'off' && !advice.value && quality.value !== 'low') {
      const at = quality.value
      const fps = await measure(SAMPLE_MS)
      if (over) return
      if (fps !== undefined && at === quality.value) {
        const better = recommend(fps, at)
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
