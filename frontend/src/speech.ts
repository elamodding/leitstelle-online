import { clipsFor, voiceOf, type Voice, type Voices } from './lib/voice'

/** Reden mehrere durcheinander, werden weitere Funksprüche nicht mehr vorgelesen. */
const MAX_WAITING = 3

let voices: Promise<Voices> | undefined
let queue: string[][] = []
let current: HTMLAudioElement | undefined

function next() {
  const line = queue[0]
  if (!line) return
  const clip = line.shift()
  if (!clip) {
    queue.shift()
    return next()
  }
  current = new Audio(`/funk/${clip}.mp3`)
  // Den folgenden Satz schon laden, damit keine Lücke entsteht.
  if (line[0]) new Audio(`/funk/${line[0]}.mp3`).preload = 'auto'
  current.onended = next
  // Ohne Eingabe des Nutzers verbietet der Browser den Ton, dann verfällt der ganze Funkspruch.
  current.play().catch(silence)
}

export function silence() {
  if (current) {
    current.onended = null
    current.pause()
    current = undefined
  }
  queue = []
}

/** Liest einen Funkspruch vor. @param urgent bricht ab, was gerade gesprochen wird */
export async function speak(text: string, speaker: { control?: boolean; mission?: { org: string; keyword: string } }, urgent = false) {
  voices ??= import('./lib/voices.json').then((m) => m.default as unknown as Voices)
  const all = await voices
  const voice: Voice = speaker.control ? 'c' : voiceOf(all, speaker.mission)
  const line = clipsFor(all, text, voice)
  if (!line.length) return
  if (urgent) silence()
  if (queue.length >= MAX_WAITING) return
  queue.push(line)
  if (queue.length === 1) next()
}
