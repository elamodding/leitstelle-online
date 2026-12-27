import { ref } from 'vue'
import { api } from './lib/api'
import { chooseVoice, isGerman, patience, sentences, spoken, surroundings } from './lib/callVoice'
import { filter, hiss, loop } from './lib/radioSound'
import { audio, bus, ready, volumes } from './lib/sound'
import type { Speaker } from './lib/types'
import { conversationOf } from './lib/callLines'
import { clipsFor } from './lib/voice'
import { gainOf } from './lib/volume'
import { loadRecording, loadVoices } from './speech'

/** Ein Satz am Telefon. */
export interface Line {
  /** Kennzeichnet die Zeile im Gespräch, solange sie gesprochen wird */
  key?: string
  text: string
  speaker: Speaker | 'CONTROL'
  /** Der gleiche Wert ergibt die gleiche Stimme. */
  seed: number
  /** Adresse der Aufnahme mit echter Stimme, wenn der Server welche anbietet */
  source?: string
  /** Erste Worte des Anrufers, daraus ergibt sich, was hinter ihm zu hören ist */
  opening?: string
}

/** Lange Gespräche laufen nicht endlos nach. */
const MAX_WAITING = 40
const PAUSE_MS = 220
const HISS_LEVEL = 0.006
const SCENE_LEVEL = 0.09

/** Zeile, die gerade gesprochen wird. */
export const talking = ref<string>()
const ONLINE = 'onlineVoices'
/** Auch Stimmen nutzen, für die der Browser den Text ins Internet schickt. */
export const online = ref(typeof localStorage !== 'undefined' && localStorage.getItem(ONLINE) === 'on')
export function toggleOnline() {
  online.value = !online.value
  localStorage.setItem(ONLINE, online.value ? 'on' : 'off')
}

const synth = () => (typeof speechSynthesis === 'undefined' ? undefined : speechSynthesis)

/** Die Liste kommt bei manchen Browsern erst nach einem Moment. */
let listed: Promise<SpeechSynthesisVoice[]> | undefined
function browserVoices(): Promise<SpeechSynthesisVoice[]> {
  const speaking = synth()
  if (!speaking) return Promise.resolve([])
  const now = speaking.getVoices()
  if (now.length) return Promise.resolve(now)
  return (listed ??= new Promise((resolve) => {
    const done = () => {
      clearTimeout(timer)
      speaking.removeEventListener?.('voiceschanged', done)
      listed = undefined
      resolve(speaking.getVoices())
    }
    const timer = setTimeout(done, 1500)
    speaking.addEventListener?.('voiceschanged', done)
  }))
}

/** Welche deutschen Stimmen der Browser hat. */
export async function germanVoices(): Promise<{ local: number; online: number }> {
  const german = (await browserVoices()).filter(isGerman)
  return { local: german.filter((v) => v.localService).length, online: german.filter((v) => !v.localService).length }
}

let queue: Line[] = []
/** Steigt beim Auflegen. Was dann noch lädt oder spricht, gehört zu einem alten Gespräch. */
let round = 0
let stop: (() => void) | undefined
/** Gespräch, das gerade zu hören ist. */
let conversation: string | undefined

/** Hörer aus der Hand gelegt: Alle schweigen sofort. */
export function hangUp() {
  round++
  queue = []
  stop?.()
  stop = undefined
  talking.value = undefined
  conversation = undefined
}

/** Das Fenster eines Gesprächs schließt. Ein anderes, das inzwischen spricht, redet weiter. */
export function leaveCall(kind: 'call' | 'crew', id: number) {
  if (conversation === `${kind}:${id}`) hangUp()
}

/** Im Klick des Nutzers aufrufen, sonst verweigert der Browser später den Ton. */
export function unlock() {
  void audio().resume()
  const speaking = synth()
  if (!speaking || speaking.speaking) return
  const silent = new SpeechSynthesisUtterance(' ')
  silent.volume = 0
  speaking.speak(silent)
}

const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms))

/** Schmales Band und gleichmäßige Lautstärke, wie es aus einem Hörer kommt. */
function handset(context: AudioContext, target: AudioNode): AudioNode {
  const input = filter(context, 'highpass', 300)
  const compressor = context.createDynamicsCompressor()
  compressor.threshold.value = -24
  compressor.ratio.value = 4
  const output = context.createGain()
  output.gain.value = 0.75
  input.connect(filter(context, 'highpass', 300)).connect(filter(context, 'peaking', 1600, 0.8, 4)).connect(compressor)
    .connect(filter(context, 'lowpass', 3400)).connect(filter(context, 'lowpass', 3400)).connect(output).connect(target)
  return input
}

/** Spielt Aufnahmen nacheinander über die Leitung. Endet auch, wenn `cancel` sie abbricht. */
function play(context: AudioContext, input: AudioNode, clips: AudioBuffer[], onStop: (cancel: () => void) => void): Promise<void> {
  return new Promise((resolve) => {
    let at = context.currentTime + 0.05
    const sources = clips.map((clip) => {
      const source = context.createBufferSource()
      source.buffer = clip
      source.connect(input)
      source.start(at)
      at += clip.duration + 0.12
      return source
    })
    const timer = setTimeout(resolve, (at - context.currentTime) * 1000)
    onStop(() => {
      clearTimeout(timer)
      sources.forEach((s) => s.stop())
      resolve()
    })
  })
}

/** Liest mit der Stimme des Browsers vor. @return ob es eine passende gibt */
async function read(line: Line, speaker: Speaker, onStop: (cancel: () => void) => void, current: () => boolean): Promise<boolean> {
  const speaking = synth()
  const choice = chooseVoice(await browserVoices(), speaker, line.seed, online.value)
  if (!speaking || !choice || !current()) return false
  const volume = Math.min(1, gainOf(volumes.phone) * gainOf(volumes.master))
  if (!volume) return false
  for (const part of sentences(spoken(line.text))) {
    if (!current()) return true
    await new Promise<void>((resolve) => {
      const utterance = new SpeechSynthesisUtterance(part)
      Object.assign(utterance, { voice: choice.voice, lang: choice.voice.lang, pitch: choice.pitch, rate: choice.rate, volume })
      const timer = setTimeout(() => done(true), patience(part) * 1000)
      function done(cancel: boolean) {
        clearTimeout(timer)
        utterance.onend = utterance.onerror = null
        if (cancel) speaking!.cancel()
        resolve()
      }
      utterance.onend = utterance.onerror = () => done(false)
      onStop(() => done(true))
      speaking.speak(utterance)
    })
  }
  return true
}

async function say(line: Line, current: () => boolean) {
  const context = audio()
  let buffers: AudioBuffer[] = []
  if (line.speaker === 'CONTROL') {
    const recorded = await loadVoices()
    // Was der Spieler selbst getippt hat, liest ihm niemand vor.
    buffers = await Promise.all((recorded ? clipsFor(recorded, line.text, 'c') : []).map((c) => loadRecording(context, c)))
    if (!buffers.length) return
  } else if (line.source) {
    const file = await api.recording(line.source).catch(() => undefined)
    const buffer = file && await context.decodeAudioData(file).catch(() => undefined)
    if (buffer) buffers = [buffer]
  }
  // Nach Sperre oder App-Wechsel steht der Ton still. Eine Aufnahme spricht dann ersatzweise der Browser.
  if (buffers.length && !await ready(context)) {
    if (line.speaker === 'CONTROL') return
    buffers = []
  }
  if (!current()) return
  talking.value = line.key
  const output = context.createGain()
  output.connect(bus('phone'))
  let cancel: (() => void) | undefined
  const onStop = (next: () => void) => void (cancel = next)
  stop = () => {
    output.disconnect()
    cancel?.()
  }
  try {
    if (line.speaker !== 'CONTROL' && context.state === 'running') await background(context, output, line.opening ?? line.text)
    if (!current()) return
    if (buffers.length) {
      await play(context, handset(context, output), buffers, onStop)
    } else if (line.speaker !== 'CONTROL') await read(line, line.speaker, onStop, current)
  } finally {
    output.disconnect()
    if (current()) {
      stop = undefined
      talking.value = undefined
    }
  }
}

/** Leises Rauschen der Leitung und, was hinter dem Anrufer zu hören ist. */
async function background(context: AudioContext, output: AudioNode, opening: string) {
  const scene = surroundings(opening)
  const buffer = scene && await loadRecording(context, `umgebung/${scene}`).catch(() => undefined)
  const now = context.currentTime
  // Beides endet mit der Zeile, dann wird der Ausgang getrennt.
  hiss(context, output, now, 60, HISS_LEVEL)
  if (buffer) loop(context, handset(context, output), buffer, now, now + 60, SCENE_LEVEL)
}

/** Spricht die Zeilen der Reihe nach. @param urgent bricht ab, was gerade gesprochen wird */
export async function tell(lines: Line[], urgent = false) {
  // Ein neues Gespräch löst das alte ab.
  const next = lines.map((l) => l.key && conversationOf(l.key)).find((c) => c)
  if (urgent || (conversation && next !== conversation)) hangUp()
  conversation = next
  const mine = round
  const current = () => mine === round
  const idle = !queue.length
  queue.push(...lines.slice(0, Math.max(0, MAX_WAITING - queue.length)))
  if (!idle) return
  while (current() && queue.length) {
    try {
      await say(queue[0]!, current)
    } catch { /* Eine Zeile ohne Ton hält das Gespräch nicht auf. */ }
    if (!current()) return
    queue.shift()
    if (queue.length) await wait(PAUSE_MS)
  }
}
