import { ref, watch } from 'vue'
import type { Feature } from './types'

/** Was im Video-Fenster läuft: das Video des Teams, eine eigene Datei oder ein Video von YouTube. */
export type VideoSource = { kind: 'TEAM' } | { kind: 'FILE'; id: string; name: string } | { kind: 'YOUTUBE'; id: string; name: string; portrait: boolean }
/** Das Video-Fenster: Platz und Größe gelten nur auf diesem Gerät. */
export interface VideoPlace { open: boolean; x: number; y: number; width: number; muted: boolean; source: VideoSource }

const KEY = 'll-video'
/** Höhe zu Breite, Hochformat, aber kürzer als bei TikTok. */
export const RATIO = 5 / 4
export const MIN_WIDTH = 120
/** @property bars Höhe der Leisten über und unter dem Bild */
export interface Shape { ratio: number; min: number; bars: number }
export const TEAM: Shape = { ratio: RATIO, min: MIN_WIDTH, bars: 0 }
/** YouTube verlangt mindestens 200 × 200 Pixel und nichts über dem Bild, darum liegen Griff und Knöpfe daneben. */
export const YOUTUBE_BARS = { top: 34, bottom: 20 }
export const youtubeShape = (portrait: boolean): Shape => ({ ratio: portrait ? 16 / 9 : 9 / 16, min: portrait ? 200 : 356, bars: YOUTUBE_BARS.top + YOUTUBE_BARS.bottom })

const START: VideoPlace = { open: false, x: 120, y: 120, width: 240, muted: true, source: { kind: 'TEAM' } }

const number = (value: unknown, otherwise: number) => (typeof value === 'number' && Number.isFinite(value) ? value : otherwise)
function source(value: unknown): VideoSource {
  const { kind, id, name, portrait } = (value ?? {}) as Record<string, unknown>
  if (typeof id !== 'string' || !/^[\w-]+$/.test(id)) return START.source
  const title = typeof name === 'string' ? name : ''
  if (kind === 'FILE') return { kind, id, name: title }
  return kind === 'YOUTUBE' ? { kind, id, name: title, portrait: portrait === true } : START.source
}

export function readPlace(text: string | null): VideoPlace {
  let saved: Partial<VideoPlace> = {}
  try {
    saved = (JSON.parse(text ?? '{}') as Partial<VideoPlace> | null) ?? {}
  } catch { /* dann gilt der übliche Platz */ }
  return {
    open: saved.open === true, x: number(saved.x, START.x), y: number(saved.y, START.y), width: number(saved.width, START.width), muted: saved.muted !== false, source: source(saved.source),
  }
}

/** Hält das Fenster ganz auf dem Bildschirm, zuerst über die Größe, dann über den Platz. */
export function fit(place: VideoPlace, screen: { width: number; height: number }, shape = TEAM): VideoPlace {
  const largest = Math.max(shape.min, Math.min(screen.width, (screen.height - shape.bars) / shape.ratio))
  const width = Math.round(Math.min(largest, Math.max(shape.min, place.width)))
  const within = (value: number, space: number) => Math.round(Math.max(0, Math.min(value, space)))
  return { ...place, width, x: within(place.x, screen.width - width), y: within(place.y, screen.height - width * shape.ratio - shape.bars) }
}

/** Darf diese Quelle gerade laufen? Eigene Videos nur im eigenen Spiel. */
export function mayShow({ kind }: VideoSource, team: boolean, has: (feature: Feature) => boolean, own: boolean): boolean {
  if (kind === 'TEAM') return team
  return own && has(kind === 'FILE' ? 'playerVideos' : 'youtubeVideos')
}

/** Liest die Nummer aus allen üblichen Links zu YouTube-Videos, auch ohne https davor. */
export function youtubeOf(text: string): { id: string; portrait: boolean } | undefined {
  const found = /^(?:https?:\/\/)?(?:(?:www|m|music)\.)?(?:youtu\.be\/|youtube(?:-nocookie)?\.com\/(?:(shorts)\/|live\/|embed\/|v\/|watch\?(?:[^#\s]*&)?v=))([\w-]{11})(?![\w-])/i.exec(text.trim())
  return found ? { id: found[2]!, portrait: found[1] !== undefined } : undefined
}

function stored(): string | null {
  try {
    return localStorage.getItem(KEY)
  } catch {
    return null
  }
}
/** YouTube erfährt beim Laden, wer zusieht. Darum fragt das Spiel je Gerät einmal, und das Ja lässt sich zurücknehmen. */
const CONSENT = 'll-youtube'
function agreedBefore(): boolean {
  try {
    return localStorage.getItem(CONSENT) === 'ja'
  } catch {
    return false
  }
}
export const youtubeAllowed = ref(agreedBefore())
export function allowYoutube(allowed: boolean) {
  youtubeAllowed.value = allowed
  try {
    if (allowed) localStorage.setItem(CONSENT, 'ja')
    else localStorage.removeItem(CONSENT)
  } catch { /* dann gilt es bis zum Neuladen */ }
}
export const videoPlace = ref<VideoPlace>(readPlace(stored()))
/** Zeigt ein Video und merkt es sich auf diesem Gerät. */
export function showVideo(from: VideoSource) {
  videoPlace.value = { ...videoPlace.value, open: true, source: from }
}
export function hideVideo() {
  videoPlace.value = { ...videoPlace.value, open: false }
}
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
