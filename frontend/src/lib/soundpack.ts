import { ORG_NAMES } from './orgs'
import type { PackSound, SoundContent } from './types'

/** Dieselben Schlüssel prüft der Server in `SoundContent.java`. */
export const PLACES: { label: string; places: { key: string; label: string; hint?: string }[] }[] = [
  { label: 'Töne', places: [
    { key: 'alert', label: 'Neuer Einsatz' },
    { key: 'ring', label: 'Klingelton bei Notrufen', hint: 'Wiederholt sich, bis du abnimmst.' },
    { key: 'call', label: 'Tonruf bei Sprechwünschen' },
    { key: 'chat', label: 'Neue Chatnachricht' },
    { key: 'alarm', label: 'Fahrzeuge alarmiert', hint: 'Ohne eigenen Ton bleibt es dabei still.' },
    { key: 'done', label: 'Einsatz abgeschlossen', hint: 'Ohne eigenen Ton bleibt es dabei still.' },
  ] },
  { label: 'Hörner', places: [
    { key: 'horn-all', label: 'Horn für alle Fahrzeuge', hint: 'Klingt bei jedem Fahrzeug, das auf der Karte mit Horn fährt, auch bei denen deines Verbunds. Was du darunter wählst, geht vor.' },
    { key: 'horn-air', label: 'Presslufthorn', hint: 'Für alle Fahrzeuge damit, außer ihre Organisation hat unten ein eigenes.' },
    { key: 'horn-electric', label: 'E-Horn', hint: 'Für alle Fahrzeuge damit, außer ihre Organisation hat unten ein eigenes.' },
    ...Object.entries(ORG_NAMES).map(([org, name]) => ({ key: `horn-${org}`, label: `Horn: ${name}` })),
  ] },
]

const count = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`
/** Zum Beispiel „3 Töne, 2 Hörner“. */
export function summaryOf({ sounds, horns }: SoundContent): string {
  const own = Object.keys(sounds)
  const tones = own.filter((k) => !k.startsWith('horn-')).length
  const all = own.length - tones + Object.keys(horns).length
  return [tones && count(tones, 'Ton', 'Töne'), all && count(all, 'Horn', 'Hörner')].filter(Boolean).join(', ') || 'noch leer'
}

export const soundUrl = (id: string) => `/api/v1/sounds/files/${id}`

export interface SoundState { name: string; description: string; content: SoundContent }

/** Führt eigene Änderungen mit denen zusammen, die jemand anderes inzwischen gespeichert hat. Bei demselben Ton gewinnt der eigene. */
export function mergeSounds(base: SoundState, mine: SoundState, theirs: SoundState): SoundState {
  const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b)
  const part = (b: Record<string, PackSound>, m: Record<string, PackSound>, t: Record<string, PackSound>) => {
    const result = { ...t }
    for (const key of new Set([...Object.keys(b), ...Object.keys(m)])) {
      const own = m[key]
      if (same(b[key], own)) continue
      if (own) result[key] = own
      else delete result[key]
    }
    return result
  }
  return {
    name: mine.name === base.name ? theirs.name : mine.name,
    description: mine.description === base.description ? theirs.description : mine.description,
    content: {
      sounds: part(base.content.sounds, mine.content.sounds, theirs.content.sounds),
      horns: part(base.content.horns, mine.content.horns, theirs.content.horns),
    },
  }
}

/** Wie in `Wave.java`: ein Kanal, 16 Bit. Für Hörner und Klingeltöne reicht das, und es bleibt klein. */
export const RATE = 24_000
const FADE = 0.004

/** Alle Kanäle zusammen, von `start` bis `end` Sekunden. Die Ränder werden ausgeblendet, sonst knackt es. */
export function cut(channels: Float32Array[], start: number, end: number, gain = 1): Float32Array {
  const from = Math.max(0, Math.round(start * RATE))
  const to = Math.min(channels[0]?.length ?? 0, Math.round(end * RATE))
  const result = new Float32Array(Math.max(0, to - from))
  const fade = Math.min(FADE * RATE, result.length / 2)
  for (let i = 0; i < result.length; i++) {
    const sum = channels.reduce((all, c) => all + c[from + i]!, 0) / channels.length
    const edge = Math.min(1, i / fade, (result.length - 1 - i) / fade)
    result[i] = Math.max(-1, Math.min(1, sum * gain * edge))
  }
  return result
}

/** So viel lauter geht es, ohne zu übersteuern. Stille bleibt still. */
export function headroom(samples: Float32Array): number {
  let peak = 0
  for (const s of samples) peak = Math.max(peak, Math.abs(s))
  return peak < 0.001 ? 1 : 0.95 / peak
}

export function wave(samples: Float32Array): ArrayBuffer {
  const buffer = new ArrayBuffer(44 + samples.length * 2)
  const view = new DataView(buffer)
  const text = (at: number, value: string) => [...value].forEach((c, i) => view.setUint8(at + i, c.charCodeAt(0)))
  text(0, 'RIFF')
  view.setUint32(4, 36 + samples.length * 2, true)
  text(8, 'WAVEfmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, 1, true)
  view.setUint32(24, RATE, true)
  view.setUint32(28, RATE * 2, true)
  view.setUint16(32, 2, true)
  view.setUint16(34, 16, true)
  text(36, 'data')
  view.setUint32(40, samples.length * 2, true)
  samples.forEach((s, i) => view.setInt16(44 + i * 2, Math.round(s * 32767), true))
  return buffer
}

export type Waveform = 'sine' | 'triangle' | 'square' | 'sawtooth'
/** @property second zweiter Ton zugleich, 0 = keiner. @property to dorthin gleitet der Ton, 0 = bleibt */
export interface Step { frequency: number; second: number; to: number; ms: number }
export interface Recipe { waveform: Waveform; steps: Step[]; repeat: number }

export const MAX_STEPS = 12
const step = (frequency: number, ms: number, second = 0, to = 0): Step => ({ frequency, second, to, ms })
/** Ausgangspunkte für eigene Töne, frei gewählte Frequenzen. */
export const RECIPES: { label: string; recipe: Recipe }[] = [
  { label: 'Zweiklang', recipe: { waveform: 'square', steps: [step(440, 600), step(585, 600)], repeat: 2 } },
  { label: 'Zweiklang, doppelt', recipe: { waveform: 'sawtooth', steps: [step(435, 750, 450), step(580, 750, 600)], repeat: 2 } },
  { label: 'Heulton', recipe: { waveform: 'sawtooth', steps: [step(500, 1800, 0, 1300), step(1300, 1800, 0, 500)], repeat: 1 } },
  { label: 'Schneller Heulton', recipe: { waveform: 'square', steps: [step(700, 180, 0, 1500), step(1500, 180, 0, 700)], repeat: 5 } },
  { label: 'Telefon', recipe: { waveform: 'triangle', steps: [step(900, 60), step(1150, 60), step(900, 60), step(1150, 60), step(900, 60), step(1150, 60), step(0, 240)], repeat: 3 } },
  { label: 'Melder', recipe: { waveform: 'sine', steps: [step(1240, 160), step(0, 80), step(1240, 160), step(0, 80), step(1860, 420)], repeat: 1 } },
  { label: 'Gong', recipe: { waveform: 'sine', steps: [step(660, 500, 1320), step(520, 900, 1040)], repeat: 1 } },
]

export const secondsOf = ({ steps, repeat }: Recipe) => (steps.reduce((sum, s) => sum + s.ms, 0) * repeat) / 1000

const WAVES: Record<Waveform, (phase: number) => number> = {
  sine: (p) => Math.sin(p * 2 * Math.PI),
  triangle: (p) => 1 - 4 * Math.abs((p % 1) - 0.5),
  square: (p) => (p % 1 < 0.5 ? 0.6 : -0.6),
  sawtooth: (p) => ((p % 1) * 2 - 1) * 0.7,
}

/** Rechnet einen gebauten Ton aus. 0 Hz ist eine Pause. */
export function render({ waveform, steps, repeat }: Recipe): Float32Array {
  const shape = WAVES[waveform]
  const parts = steps.map(({ frequency, second, to, ms }) => {
    const samples = new Float32Array(Math.round((ms / 1000) * RATE))
    const fade = Math.min(0.006 * RATE, samples.length / 2)
    let phase = 0
    let other = 0
    for (let i = 0; i < samples.length && frequency > 0; i++) {
      const glide = to > 0 ? (to / frequency) ** (i / samples.length) : 1
      phase += (frequency * glide) / RATE
      other += (second * glide) / RATE
      const value = second > 0 ? (shape(phase) + shape(other)) / 2 : shape(phase)
      samples[i] = value * 0.8 * Math.min(1, i / fade, (samples.length - 1 - i) / fade)
    }
    return samples
  })
  const once = parts.reduce((sum, p) => sum + p.length, 0)
  const result = new Float32Array(once * repeat)
  for (let r = 0, at = 0; r < repeat; r++) for (const p of parts) {
    result.set(p, at)
    at += p.length
  }
  // Rechteck und Sägezahn klingen roh, ein sanfter Tiefpass nimmt die Schärfe.
  if (waveform === 'square' || waveform === 'sawtooth') {
    for (let i = 1, last = 0; i < result.length; i++) last = result[i] = last + 0.35 * (result[i]! - last)
  }
  return result
}
