import { reactive, watch } from 'vue'
import { gainOf, readVolumes, type Channel } from './volume'

let context: AudioContext | undefined

/** Browser erlauben Ton erst nach einer Eingabe des Nutzers. */
export function audio(): AudioContext {
  context ??= new AudioContext()
  // Safari kennt neben „suspended“ auch „interrupted“, etwa nach einem Anruf.
  if (context.state !== 'running') void context.resume().catch(() => undefined)
  return context
}

/** Wartet kurz, bis der Browser den Ton freigibt. @return ob etwas zu hören sein wird */
export async function ready(context: AudioContext): Promise<boolean> {
  if (context.state !== 'running') {
    await Promise.race([context.resume().catch(() => undefined), new Promise((resolve) => setTimeout(resolve, 400))])
  }
  return context.state === 'running'
}

const KEY = 'volumes'
export const volumes = reactive(readVolumes(typeof localStorage === 'undefined' ? null : localStorage.getItem(KEY)))
const buses = new Map<Channel, GainNode>()

/** Hierüber läuft jeder Ton seiner Art, damit die Regler auch auf laufende Töne wirken. */
export function bus(channel: Channel): GainNode {
  let node = buses.get(channel)
  if (!node) {
    const context = audio()
    node = context.createGain()
    node.gain.value = gainOf(volumes[channel])
    node.connect(channel === 'master' ? context.destination : bus('master'))
    buses.set(channel, node)
  }
  return node
}

let received = false
watch(volumes, () => {
  if (!received) localStorage.setItem(KEY, JSON.stringify(volumes))
  for (const [channel, node] of buses) node.gain.setTargetAtTime(gainOf(volumes[channel]), node.context.currentTime, 0.02)
}, { flush: 'sync' })
/** Mit zwei Fenstern gelten die Regler in beiden. Zurückschreiben würde das andere Fenster wieder wecken. */
export function receiveVolumes(event: Pick<StorageEvent, 'key' | 'newValue'>) {
  if (event.key !== KEY) return
  received = true
  Object.assign(volumes, readVolumes(event.newValue))
  received = false
}
if (typeof window !== 'undefined') window.addEventListener('storage', receiveVolumes)

/** Ein eigener Ton aus einem Soundpack. */
export interface Sample {
  buffer: AudioBuffer
  /** 1 = wie aufgenommen */
  gain: number
}
/** Töne des gewählten Soundpacks. Was fehlt, klingt wie im Spiel üblich. */
let samples: { sounds: Map<string, Sample>; horns: Map<string, Sample> } = { sounds: new Map(), horns: new Map() }
export const setSamples = (next: typeof samples) => void (samples = next)
export const sampleOf = (place: string) => samples.sounds.get(place)

/** Eigenes Horn: erst das des Fahrzeugtyps, dann das der Organisation, dann das der Hornart, zuletzt das für alle. */
export const hornSample = (type: { key: string; org: string } | undefined, horn: string | undefined) =>
  type && horn ? samples.horns.get(type.key) ?? samples.sounds.get(`horn-${type.org}`) ?? samples.sounds.get(`horn-${horn}`) ?? samples.sounds.get('horn-all') : undefined

/** Aufnahmen sind viel lauter ausgesteuert als die erzeugten Töne des Spiels. */
export const OWN_LEVEL = 0.3

/** @return hält den Ton an */
export function playSample({ buffer, gain }: Sample, target: AudioNode): () => void {
  const source = target.context.createBufferSource()
  source.buffer = buffer
  const level = target.context.createGain()
  level.gain.value = gain * OWN_LEVEL
  source.connect(level).connect(target)
  source.start()
  source.onended = () => level.disconnect()
  return () => source.stop()
}

function play(tones: { frequency: number; at: number; length: number }[], target: AudioNode) {
  const context = audio()
  for (const { frequency, at, length } of tones) {
    const oscillator = context.createOscillator()
    const gain = context.createGain()
    const start = context.currentTime + at
    oscillator.frequency.value = frequency
    gain.gain.setValueAtTime(0.08, start)
    gain.gain.exponentialRampToValueAtTime(0.001, start + length)
    oscillator.connect(gain).connect(target)
    oscillator.start(start)
    oscillator.stop(start + length + 0.01)
  }
}

/** So lange darf der Browser brauchen, um den Ton nach einem Klick freizugeben. */
const UNLOCK_MS = 1000

/** Solange der Browser den Ton sperrt, fällt er aus. Sonst kämen beim ersten Klick alle aufgelaufenen auf einmal. */
function whenAudible(start: () => void) {
  const context = audio()
  if (context.state === 'running') return start()
  const asked = Date.now()
  void context.resume().then(() => { if (Date.now() - asked < UNLOCK_MS) start() })
}

const running = new Map<string, () => void>()
/** Ein eigener Ton kann lang sein. Der nächste an derselben Stelle löst ihn ab, statt sich darüberzulegen. */
function playOwn(place: string, own: Sample, channel: Channel) {
  whenAudible(() => {
    hush(place)
    running.set(place, playSample(own, bus(channel)))
  })
}
/** Hält den eigenen Ton dieser Stelle an. */
export function hush(place: string) {
  running.get(place)?.()
  running.delete(place)
}

function alert(place: 'alert' | 'chat', channel: Channel) {
  const own = sampleOf(place)
  if (own) playOwn(place, own, channel)
  else whenAudible(() => play([660, 880].map((frequency, i) => ({ frequency, at: i * 0.16, length: 0.15 })), bus(channel)))
}

/** Kurzer Zweiton für neue Einsätze. */
export const playAlert = (channel: Channel = 'missions') => alert('alert', channel)
export const playChat = () => alert('chat', 'chat')

/** Ohne Soundpack bleibt es dabei still. */
export function playEffect(place: 'alarm' | 'done') {
  const own = sampleOf(place)
  if (own) playOwn(place, own, 'effects')
}

const REPEAT_MS = 3000
const PAUSE_MS = 600

/** Einmal Klingeln: ein Triller aus schnell wechselnden Tönen. */
const ring = () => play(Array.from({ length: 14 }, (_, i) => ({ frequency: i % 2 ? 1050 : 840, at: i * 0.07, length: 0.07 })), bus('ring'))

/** Klingelt, bis die Rückgabe aufgerufen wird. @param once nur einmal, zum Probehören */
export function startRinging(once = false): () => void {
  const own = sampleOf('ring')
  let ended = false
  let stop: (() => void) | undefined
  const again = () => whenAudible(() => {
    if (ended) return
    if (own) stop = playSample(own, bus('ring'))
    else ring()
  })
  again()
  const timer = once ? undefined : setInterval(again, own ? Math.max(REPEAT_MS, own.buffer.duration * 1000 + PAUSE_MS) : REPEAT_MS)
  return () => {
    ended = true
    clearInterval(timer)
    stop?.()
  }
}
