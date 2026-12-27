import { audio, bus, OWN_LEVEL, type Sample } from './sound'
import type { VehicleType } from './types'
import { isAirborne } from './vehicles'

export type Horn = 'air' | 'electric'

const silent = (type: VehicleType) => type.icon === 'helicopter' || type.icon === 'boat'

/** Beim THW wählt der Spieler das Horn, solange der Typ keines vorgibt. */
export const hornChoice = (type: VehicleType) =>
  type.org === 'thw' && !isAirborne(type) && type.icon !== 'boat' && !type.capabilities.horn

/**
 * Große Fahrzeuge der Feuerwehr haben ein Presslufthorn, beim THW entscheidet der Spieler. Rettungswagen und NEF
 * wechseln an Kreuzungen vom E-Horn zum Presslufthorn. Mit `capabilities.horn` lässt es sich je Fahrzeug festlegen.
 *
 * @param crossing das Fahrzeug fährt gerade langsam über eine Kreuzung
 */
export function hornOf(type: VehicleType | undefined, airHorn = false, crossing = false): Horn | undefined {
  if (!type || silent(type)) return undefined
  const { horn } = type.capabilities
  if (horn === 'air' || horn === 'electric') return horn
  if (horn !== 'mixed' && type.org === 'thw') return airHorn ? 'air' : 'electric'
  if (horn === 'mixed' || ['RTW', 'NEF'].includes(type.capabilities.roles?.[0] ?? '')) return crossing ? 'air' : 'electric'
  const large = ['truck', 'ladder', 'crane', 'swap'].includes(type.icon) || type.icon.startsWith('img:')
  return large && type.org === 'fire' ? 'air' : 'electric'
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

/** So lange läuft ein eigenes Horn ohne neuen Aufruf weiter. Im Hintergrund zeichnet der Browser die Karte nicht mehr. */
const KEEP_SECONDS = 1

let output: GainNode | undefined
let current: Horn | Sample | undefined
let own: { sample: Sample; source: AudioBufferSourceNode; level: GainNode; until: number } | undefined
let nextTone = 0
let high = false

/** Das Horn aus dem Soundpack läuft als Schleife, bis ein anderes an der Reihe ist. */
function playOwn(sample: Sample | undefined, context: AudioContext, target: AudioNode) {
  if (own && own.sample === sample) return keep(own, context.currentTime)
  if (own) {
    own.level.gain.cancelScheduledValues(context.currentTime)
    own.level.gain.setTargetAtTime(0, context.currentTime, 0.04)
    own.source.stop(context.currentTime + 0.25)
    own = undefined
  }
  if (!sample) return
  const level = context.createGain()
  const source = loopOf(context, sample)
  source.connect(level).connect(target)
  source.onended = () => level.disconnect()
  source.start()
  own = { sample, source, level, until: 0 }
  keep(own, context.currentTime)
}

/** Schiebt das Verstummen hinaus. */
function keep(horn: NonNullable<typeof own>, now: number) {
  if (horn.until - now > KEEP_SECONDS / 2) return
  const { gain } = horn.level
  gain.cancelScheduledValues(now)
  gain.setValueAtTime(horn.sample.gain * OWN_LEVEL, now)
  horn.until = now + KEEP_SECONDS
  gain.setValueAtTime(0, horn.until)
}

function loopOf(context: BaseAudioContext, { buffer }: Sample) {
  const source = context.createBufferSource()
  source.buffer = buffer
  source.loop = true
  return source
}

/** Regelmäßig aufrufen, solange ein Horn zu hören sein soll. Ohne `horn` verstummt es. */
export function sound(horn: Horn | undefined, volume = 0, sample?: Sample) {
  if (!horn && !output) return
  const context = audio()
  if (!output) {
    output = context.createGain()
    output.gain.value = 0
    output.connect(bus('horn'))
  }
  output.gain.setTargetAtTime(horn ? volume : 0, context.currentTime, 0.08)
  if (!horn || context.state !== 'running') {
    current = undefined
    playOwn(undefined, context, output)
    return
  }
  playOwn(sample, context, output)
  if (sample) {
    current = sample
    return
  }
  if (horn !== current) {
    current = horn
    high = false
    nextTone = Math.max(nextTone, context.currentTime + 0.02)
  }
  if (nextTone < context.currentTime) nextTone = context.currentTime + 0.02
  if (nextTone - context.currentTime < 0.3) {
    nextTone = tone(context, output, SOUNDS[horn], nextTone, high)
    high = !high
  }
}

/** Das Horn für eine feste Zeit, ohne abgeschnittenen Ton am Ende. */
export function hornTones(context: BaseAudioContext, target: AudioNode, horn: Horn, start: number, end: number, sample?: Sample) {
  if (sample) {
    const level = context.createGain()
    level.gain.value = sample.gain * OWN_LEVEL
    const source = loopOf(context, sample)
    source.connect(level).connect(target)
    source.start(start)
    source.stop(Math.max(start, end))
    return
  }
  for (let at = start, up = false; at < end; up = !up) at = tone(context, target, SOUNDS[horn], at, up)
}

function tone(context: BaseAudioContext, target: AudioNode, horn: (typeof SOUNDS)[Horn], start: number, up: boolean): number {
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
  for (const frequency of horn.tones[up ? 1 : 0]) {
    const oscillator = context.createOscillator()
    oscillator.type = horn.wave
    oscillator.frequency.value = frequency
    oscillator.connect(filter)
    oscillator.start(start)
    oscillator.stop(end)
  }
  return end
}
