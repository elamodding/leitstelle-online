import { reactive, watch } from 'vue'
import { gainOf, readVolumes, type Channel } from './volume'

let context: AudioContext | undefined

/** Browser erlauben Ton erst nach einer Eingabe des Nutzers. */
export function audio(): AudioContext {
  context ??= new AudioContext()
  if (context.state === 'suspended') void context.resume()
  return context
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

watch(volumes, () => {
  localStorage.setItem(KEY, JSON.stringify(volumes))
  for (const [channel, node] of buses) node.gain.setTargetAtTime(gainOf(volumes[channel]), node.context.currentTime, 0.02)
}, { flush: 'sync' })
// Mit zwei Fenstern gelten die Regler in beiden.
if (typeof window !== 'undefined') window.addEventListener('storage', (e) => e.key === KEY && Object.assign(volumes, readVolumes(e.newValue)))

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

/** Eigenes Horn: erst das des Fahrzeugtyps, dann das der Organisation, dann das der Hornart. */
export const hornSample = (type: { key: string; org: string } | undefined, horn: string | undefined) =>
  type && horn ? samples.horns.get(type.key) ?? samples.sounds.get(`horn-${type.org}`) ?? samples.sounds.get(`horn-${horn}`) : undefined

/** @return hält den Ton an */
export function playSample({ buffer, gain }: Sample, target: AudioNode): () => void {
  const source = target.context.createBufferSource()
  source.buffer = buffer
  const level = target.context.createGain()
  level.gain.value = gain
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

function alert(place: 'alert' | 'chat', channel: Channel) {
  const own = sampleOf(place)
  if (own) playSample(own, bus(channel))
  else play([660, 880].map((frequency, i) => ({ frequency, at: i * 0.16, length: 0.15 })), bus(channel))
}

/** Kurzer Zweiton für neue Einsätze. */
export const playAlert = () => alert('alert', 'missions')
export const playChat = () => alert('chat', 'chat')

/** Ohne Soundpack bleibt es dabei still. */
export function playEffect(place: 'alarm' | 'done') {
  const own = sampleOf(place)
  if (own) playSample(own, bus('effects'))
}

const REPEAT_MS = 3000
const PAUSE_MS = 600

/** Einmal Klingeln: ein Triller aus schnell wechselnden Tönen. */
const ring = () => play(Array.from({ length: 14 }, (_, i) => ({ frequency: i % 2 ? 1050 : 840, at: i * 0.07, length: 0.07 })), bus('ring'))

/** Klingelt, bis die Rückgabe aufgerufen wird. @param once nur einmal, zum Probehören */
export function startRinging(once = false): () => void {
  const own = sampleOf('ring')
  let stop: (() => void) | undefined
  const again = () => (own ? (stop = playSample(own, bus('ring'))) : ring())
  again()
  const timer = once ? undefined : setInterval(again, own ? Math.max(REPEAT_MS, own.buffer.duration * 1000 + PAUSE_MS) : REPEAT_MS)
  return () => {
    clearInterval(timer)
    stop?.()
  }
}
