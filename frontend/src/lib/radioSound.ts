import { hornTones, type Horn } from './siren'
import type { Sample } from './sound'

/** Hintergrund an der Einsatzstelle, jeweils eine Aufnahme in `public/funk/umgebung`. */
export type Scene = 'alarm' | 'boat' | 'crowd' | 'engine' | 'fire' | 'hose' | 'monitor' | 'pump' | 'rotor' | 'saw' | 'traffic' | 'wind'

/** Ein weiteres Fahrzeug, das gleich an der Einsatzstelle eintrifft. */
export interface Approach {
  /** Fehlt bei Hubschraubern, die hört man am Rotor. */
  horn?: Horn
  /** Horn aus dem Soundpack */
  sample?: Sample
  /** Sekunden bis zur Ankunft, vom Beginn des Funkspruchs an */
  arrival: number
}

export interface Transmission {
  clips: AudioBuffer[]
  /** Leer, wenn die Leitstelle spricht: Dort ist es ruhig. */
  scene: AudioBuffer[]
  rotor?: AudioBuffer
  approach?: Approach
  /** Handfunkgerät an der Einsatzstelle, sonst ein fester Platz mit besserem Mikrofon */
  handheld: boolean
  /** Lautstärke der Umgebung, 1 = üblich */
  ambience?: number
}

/** So lange vor der Ankunft ist ein Fahrzeug zu hören. */
export const AUDIBLE_SECONDS = 30
/** Nach dem Drücken der Sprechtaste und dem Freizeichen fängt der Sprecher an. */
const LEAD = 0.42
const GAP = 0.14
/** Danach lässt er die Taste los. */
const TAIL = 0.3
const SCENE_LEVEL = 0.26
const APPROACH_LEVEL = 1.5

/** Von 0 (weit weg) bis 1 (steht daneben), quadratisch wie der Schall. */
export const loudness = (secondsToArrival: number) =>
  secondsToArrival >= AUDIBLE_SECONDS ? 0 : secondsToArrival < 0 ? 0 : (1 - secondsToArrival / AUDIBLE_SECONDS) ** 2

let noise: AudioBuffer | undefined
function noiseOf(context: BaseAudioContext): AudioBuffer {
  if (noise?.sampleRate !== context.sampleRate) {
    noise = context.createBuffer(1, context.sampleRate * 2, context.sampleRate)
    const samples = noise.getChannelData(0)
    for (let i = 0; i < samples.length; i++) samples[i] = Math.random() * 2 - 1
  }
  return noise!
}

export function filter(context: BaseAudioContext, type: BiquadFilterType, frequency: number, q = 0.7, gain = 0) {
  const node = context.createBiquadFilter()
  node.type = type
  node.frequency.value = frequency
  node.Q.value = q
  node.gain.value = gain
  return node
}

/** Der übersteuerte Verstärker eines Funkgeräts rundet laute Stellen ab. */
function crunch(context: BaseAudioContext, amount: number) {
  const shaper = context.createWaveShaper()
  shaper.curve = Float32Array.from({ length: 1025 }, (_, i) => Math.tanh((i / 512 - 1) * amount) / Math.tanh(amount))
  return shaper
}

/** Mikrofon, Funkstrecke und Lautsprecher: schmales Band, gleichmäßig laut, leicht verzerrt. */
function radio(context: BaseAudioContext, target: AudioNode, handheld: boolean): AudioNode {
  const input = filter(context, 'highpass', handheld ? 420 : 300)
  const compressor = context.createDynamicsCompressor()
  compressor.threshold.value = -26
  compressor.ratio.value = 6
  compressor.attack.value = 0.004
  compressor.release.value = 0.16
  const output = context.createGain()
  output.gain.value = 0.34
  input.connect(filter(context, 'highpass', handheld ? 420 : 300))
    .connect(filter(context, 'peaking', 1700, 0.9, handheld ? 6 : 3))
    .connect(compressor).connect(crunch(context, handheld ? 2.6 : 1.4))
    .connect(filter(context, 'lowpass', handheld ? 2900 : 3500)).connect(filter(context, 'lowpass', handheld ? 2900 : 3500))
    .connect(output).connect(target)
  return input
}

export function hiss(context: BaseAudioContext, target: AudioNode, start: number, length: number, level: number) {
  const source = context.createBufferSource()
  source.buffer = noiseOf(context)
  source.loop = true
  const gain = context.createGain()
  gain.gain.setValueAtTime(0, start)
  gain.gain.linearRampToValueAtTime(level, start + 0.006)
  gain.gain.setValueAtTime(level, start + length - 0.012)
  gain.gain.linearRampToValueAtTime(0, start + length)
  source.connect(filter(context, 'bandpass', 1800, 0.5)).connect(gain).connect(target)
  source.start(start, Math.random())
  source.stop(start + length)
}

export function beep(context: BaseAudioContext, target: AudioNode, frequency: number, start: number, length: number, level: number) {
  const oscillator = context.createOscillator()
  oscillator.frequency.value = frequency
  const gain = context.createGain()
  gain.gain.setValueAtTime(0, start)
  gain.gain.linearRampToValueAtTime(level, start + 0.005)
  gain.gain.setValueAtTime(level, start + length - 0.01)
  gain.gain.linearRampToValueAtTime(0, start + length)
  oscillator.connect(gain).connect(target)
  oscillator.start(start)
  oscillator.stop(start + length)
}

export function loop(context: BaseAudioContext, target: AudioNode, buffer: AudioBuffer, start: number, end: number, level: AudioNode | number) {
  const source = context.createBufferSource()
  source.buffer = buffer
  source.loop = true
  const gain = typeof level === 'number' ? context.createGain() : level
  if (typeof level === 'number') (gain as GainNode).gain.value = level
  source.connect(gain).connect(target)
  source.start(start, Math.random() * buffer.duration)
  source.stop(end)
}

/** Kurzer Tonruf, wenn ein Fahrzeug sprechen möchte. */
export function callTone(context: BaseAudioContext, target: AudioNode, start = context.currentTime) {
  for (const at of [0, 0.3]) {
    beep(context, target, 1060, start + at, 0.1, 0.16)
    beep(context, target, 1400, start + at + 0.12, 0.13, 0.16)
  }
}

/**
 * Plant einen Funkspruch ein: Sprechtaste, Freizeichen, Sätze mit den Geräuschen der Umgebung, Rauschen beim Loslassen.
 *
 * @return wann alles vorbei ist, in der Zeit von `context`
 */
export function transmit(context: BaseAudioContext, target: AudioNode, { clips, scene, rotor, approach, handheld, ambience = 1 }: Transmission, start: number): number {
  const speech = start + LEAD
  const end = speech + clips.reduce((sum, c) => sum + c.duration, 0) + GAP * (clips.length - 1) + TAIL
  const input = radio(context, target, handheld)

  hiss(context, target, start, 0.045, 0.16)
  beep(context, target, 1320, start + 0.09, 0.07, 0.045)
  beep(context, target, 1320, start + 0.2, 0.07, 0.045)
  hiss(context, target, start + 0.045, end - start - 0.045, handheld ? 0.007 : 0.003)
  // Beim Loslassen der Taste rauscht es kurz auf, bis die Rauschsperre schließt.
  hiss(context, target, end, handheld ? 0.13 : 0.06, 0.12)

  let at = speech
  for (const clip of clips) {
    const source = context.createBufferSource()
    source.buffer = clip
    source.connect(input)
    source.start(at)
    at += clip.duration + GAP
  }

  if (scene.length) {
    const level = (SCENE_LEVEL * ambience) / Math.sqrt(scene.length)
    // Erst mit gedrückter Taste ist die Umgebung zu hören.
    const background = context.createGain()
    background.gain.setValueAtTime(0, start + 0.05)
    background.gain.linearRampToValueAtTime(level, start + 0.12)
    background.gain.setValueAtTime(level, end - 0.02)
    background.gain.linearRampToValueAtTime(0, end)
    background.connect(input)
    for (const buffer of scene) loop(context, background, buffer, start + 0.05, end, 1)
  }

  if (approach && approach.arrival < AUDIBLE_SECONDS) {
    const passing = context.createGain()
    // Aus der Ferne kommen vor allem die tiefen Töne an.
    const distance = filter(context, 'lowpass', 900)
    const steps = Math.ceil((end - start) * 4)
    for (let i = 0; i <= steps; i++) {
      const time = start + ((end - start) * i) / steps
      const level = loudness(approach.arrival - (time - start))
      passing.gain[i ? 'linearRampToValueAtTime' : 'setValueAtTime'](ambience * level * (approach.horn ? APPROACH_LEVEL : SCENE_LEVEL * 1.6), time)
      distance.frequency[i ? 'linearRampToValueAtTime' : 'setValueAtTime'](900 + level * 3000, time)
    }
    passing.gain.linearRampToValueAtTime(0, end + 0.01)
    passing.connect(distance).connect(input)
    if (approach.horn) hornTones(context, passing, approach.horn, start + 0.05, Math.min(end, start + approach.arrival), approach.sample)
    else if (rotor) loop(context, passing, rotor, start + 0.05, end, 1)
  }
  return end + 0.15
}
