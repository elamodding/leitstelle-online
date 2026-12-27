import { ref, watch } from 'vue'

/** Das Video-Fenster: Platz und Größe gelten nur auf diesem Gerät. */
export interface VideoPlace { open: boolean; x: number; y: number; width: number; muted: boolean }

const KEY = 'll-video'
/** Höhe zu Breite, Hochformat, aber kürzer als bei TikTok. */
export const RATIO = 5 / 4
export const MIN_WIDTH = 120
const START: VideoPlace = { open: false, x: 120, y: 120, width: 240, muted: true }

const number = (value: unknown, otherwise: number) => (typeof value === 'number' && Number.isFinite(value) ? value : otherwise)

export function readPlace(text: string | null): VideoPlace {
  let saved: Partial<VideoPlace> = {}
  try {
    saved = (JSON.parse(text ?? '{}') as Partial<VideoPlace> | null) ?? {}
  } catch { /* dann gilt der übliche Platz */ }
  return { open: saved.open === true, x: number(saved.x, START.x), y: number(saved.y, START.y), width: number(saved.width, START.width), muted: saved.muted !== false }
}

/** Hält das Fenster ganz auf dem Bildschirm, zuerst über die Größe, dann über den Platz. */
export function fit(place: VideoPlace, screen: { width: number; height: number }): VideoPlace {
  const largest = Math.max(MIN_WIDTH, Math.min(screen.width, screen.height / RATIO))
  const width = Math.round(Math.min(largest, Math.max(MIN_WIDTH, place.width)))
  const within = (value: number, space: number) => Math.round(Math.max(0, Math.min(value, space)))
  return { ...place, width, x: within(place.x, screen.width - width), y: within(place.y, screen.height - width * RATIO) }
}

function stored(): string | null {
  try {
    return localStorage.getItem(KEY)
  } catch {
    return null
  }
}
export const videoPlace = ref<VideoPlace>(readPlace(stored()))
let timer: ReturnType<typeof setTimeout> | undefined
/** Beim Ziehen ändert sich der Platz laufend, gespeichert wird erst danach. */
watch(videoPlace, () => {
  clearTimeout(timer)
  timer = setTimeout(() => {
    try {
      localStorage.setItem(KEY, JSON.stringify(videoPlace.value))
    } catch { /* dann gilt es bis zum Neuladen */ }
  }, 200)
})
