import { shallowRef } from 'vue'
import { transmit, callTone, type Approach, type Scene, type Transmission } from './lib/radioSound'
import { audio } from './lib/sound'
import { clipsFor, sceneOf, voiceOf, type Voices } from './lib/voice'

export interface Speaker {
  control?: boolean
  mission?: { org: string; keyword: string }
  /** Die Arbeiten sind schon fortgeschritten, das ändert die Geräusche an der Einsatzstelle. */
  progress?: boolean
  /** Gleich eintreffendes Fahrzeug. Erst beim Senden gefragt, bis dahin vergeht Zeit. */
  approach?: () => Approach | undefined
  /** Geräusche der Umgebung mitsenden */
  ambience?: boolean
}

/** Reden mehrere durcheinander, werden weitere Funksprüche nicht mehr vorgelesen. */
const MAX_WAITING = 6
const PAUSE_MS = 250

/** Verzeichnis der Aufnahmen, leer bis zum ersten Laden. */
export const voices = shallowRef<Voices>()
let loading: Promise<Voices> | undefined
export const loadVoices = () => (loading ??= import('./lib/voices.json').then((m) => (voices.value = m.default as unknown as Voices)))

/** Gibt es zu diesem Text eine Aufnahme? */
export const canSpeak = (text: string, control: boolean) => !!voices.value && clipsFor(voices.value, text, control ? 'c' : 'a').length > 0

let queue: { clips: string[]; speaker: Speaker }[] = []
let output: GainNode | undefined
let timer: ReturnType<typeof setTimeout> | undefined

async function load(context: AudioContext, name: string): Promise<AudioBuffer> {
  const response = await fetch(`/funk/${name}.mp3`)
  if (!response.ok) throw new Error(`Aufnahme ${name} fehlt`)
  return context.decodeAudioData(await response.arrayBuffer())
}

async function next() {
  const line = queue[0]
  if (!line) return
  const proceed = () => {
    if (queue[0] !== line) return
    queue.shift()
    void next()
  }
  try {
    const context = audio()
    const { control, mission, progress, approach, ambience } = line.speaker
    const near = control || !ambience ? undefined : approach?.()
    const scenes: Scene[] = control || !ambience ? [] : sceneOf(await loadVoices(), mission, progress)
    // Ohne Hintergrund bleibt der Funkspruch verständlich, eine fehlende Aufnahme davon ist kein Grund zu schweigen.
    const background = (name: Scene) => load(context, `umgebung/${name}`).catch(() => undefined)
    const [clips, scene, rotor] = await Promise.all([
      Promise.all(line.clips.map((c) => load(context, c))),
      Promise.all(scenes.map(background)),
      near && !near.horn ? background('rotor') : undefined,
    ])
    if (queue[0] !== line) return
    // Ohne Eingabe des Nutzers verbietet der Browser den Ton, dann verfällt der Funkspruch.
    if (context.state !== 'running') return silence()
    output = context.createGain()
    output.connect(context.destination)
    const transmission: Transmission = { clips, scene: scene.filter((s) => !!s), rotor, approach: near, handheld: !control }
    const end = transmit(context, output, transmission, context.currentTime + 0.03)
    timer = setTimeout(proceed, (end - context.currentTime) * 1000 + PAUSE_MS)
  } catch {
    proceed()
  }
}

export function silence() {
  clearTimeout(timer)
  output?.disconnect()
  output = undefined
  queue = []
}

/** Liest einen Funkspruch vor. @param urgent bricht ab, was gerade gesprochen wird */
export async function speak(text: string, speaker: Speaker, urgent = false) {
  // Noch im Klick des Nutzers, später verweigert der Browser den Ton.
  audio()
  const all = await loadVoices()
  const clips = clipsFor(all, text, speaker.control ? 'c' : voiceOf(all, speaker.mission))
  if (!clips.length) return
  if (urgent) silence()
  if (queue.length >= MAX_WAITING) return
  queue.push({ clips, speaker })
  if (queue.length === 1) void next()
}

/** Ein Fahrzeug möchte sprechen. Bis der Spieler annimmt, bleibt es bei diesem Ton. */
export const playCall = () => callTone(audio(), audio().destination)
