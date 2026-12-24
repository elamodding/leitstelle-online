import { audio } from './sound'
import type { VehicleType } from './types'

export type Horn = 'air' | 'electric'

/**
 * Große Fahrzeuge von Feuerwehr und THW haben ein Presslufthorn, alle anderen ein elektronisches Horn. Mit
 * `capabilities.horn` lässt es sich je Fahrzeug festlegen.
 */
export function hornOf(type: VehicleType | undefined): Horn | undefined {
  if (!type || type.icon === 'helicopter' || type.icon === 'boat') return undefined
  const { horn } = type.capabilities
  if (horn === 'air' || horn === 'electric') return horn
  const large = ['truck', 'ladder', 'crane', 'swap'].includes(type.icon) || type.icon.startsWith('img:')
  return large && (type.org === 'fire' || type.org === 'thw') ? 'air' : 'electric'
}

/** Erst ab hier ist das Horn zu hören, Straßen sind dann einzeln zu erkennen. */
export const HORN_ZOOM = 16

/** Lautstärke von 0 bis 1: leiser zum Kartenrand, lauter beim Heranzoomen. `offset` 0 = Mitte, 1 = Rand. */
export const hornVolume = (zoom: number, offset: number) =>
  zoom < HORN_ZOOM || offset >= 1 ? 0 : (1 - offset) * Math.min(1, 0.5 + (zoom - HORN_ZOOM) * 0.25)

/** Beide wechseln zwischen a und d, das Presslufthorn mit seinem typischen Doppelklang. */
const SOUNDS = {
  air: { wave: 'sawtooth', tones: [[435, 450], [580, 600]], length: 0.75, attack: 0.05, cutoff: 2600, gain: 0.05 },
  electric: { wave: 'square', tones: [[440], [585]], length: 0.62, attack: 0.008, cutoff: 1500, gain: 0.045 },
} as const

let output: GainNode | undefined
let current: Horn | undefined
let nextTone = 0
let high = false

/** Regelmäßig aufrufen, solange ein Horn zu hören sein soll. Ohne `horn` verstummt es. */
export function sound(horn: Horn | undefined, volume = 0) {
  if (!horn && !output) return
  const context = audio()
  if (!output) {
    output = context.createGain()
    output.gain.value = 0
    output.connect(context.destination)
  }
  output.gain.setTargetAtTime(horn ? volume : 0, context.currentTime, 0.08)
  if (!horn || context.state !== 'running') {
    current = undefined
    return
  }
  if (horn !== current) {
    current = horn
    high = false
    nextTone = Math.max(nextTone, context.currentTime + 0.02)
  }
  if (nextTone < context.currentTime) nextTone = context.currentTime + 0.02
  if (nextTone - context.currentTime < 0.3) nextTone = tone(context, output, SOUNDS[horn], nextTone)
}

function tone(context: AudioContext, target: AudioNode, horn: (typeof SOUNDS)[Horn], start: number): number {
  const end = start + horn.length
  const filter = context.createBiquadFilter()
  filter.type = 'lowpass'
  filter.frequency.value = horn.cutoff
  const envelope = context.createGain()
  envelope.gain.setValueAtTime(0, start)
  envelope.gain.linearRampToValueAtTime(horn.gain, start + horn.attack)
  envelope.gain.setValueAtTime(horn.gain, end - 0.04)
  envelope.gain.linearRampToValueAtTime(0, end)
  filter.connect(envelope).connect(target)
  for (const frequency of horn.tones[high ? 1 : 0]) {
    const oscillator = context.createOscillator()
    oscillator.type = horn.wave
    oscillator.frequency.value = frequency
    oscillator.connect(filter)
    oscillator.start(start)
    oscillator.stop(end)
  }
  high = !high
  return end
}
