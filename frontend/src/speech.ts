import { shallowRef } from 'vue'
import { transmit, callTone, type Approach, type Scene, type Transmission } from './lib/radioSound'
import { audio, bus, playSample, sampleOf, volumes } from './lib/sound'
import { clipsFor, speakerOf, type Voices } from './lib/voice'
import { gainOf } from './lib/volume'

export interface Speaker {
  control?: boolean
  mission?: { org: string; keyword: string }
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
let loading: Promise<Voices | undefined> | undefined
export const loadVoices = () => (loading ??= import('./lib/voices.json').then(
  (m) => (voices.value = m.default as unknown as Voices),
  // Nach einem Netzausfall klappt es beim nächsten Mal.
  () => void (loading = undefined),
))

/** Gibt es zu diesem Text eine Aufnahme? */
export const canSpeak = (text: string, control: boolean) => !!voices.value && clipsFor(voices.value, text, control ? 'c' : 'a').length > 0

let queue: { clips: string[]; scene: Scene[]; speaker: Speaker }[] = []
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
    const near = () => (line.scene.length ? line.speaker.approach?.() : undefined)
    const helicopter = near()
    // Ohne Hintergrund bleibt der Funkspruch verständlich, eine fehlende Aufnahme davon ist kein Grund zu schweigen.
    const background = (name: Scene) => load(context, `umgebung/${name}`).catch(() => undefined)
    const [clips, scene, rotor] = await Promise.all([
      Promise.all(line.clips.map((c) => load(context, c))),
      Promise.all(line.scene.map(background)),
      helicopter && !helicopter.horn ? background('rotor') : undefined,
    ])
    if (queue[0] !== line) return
    // Ohne Eingabe des Nutzers verbietet der Browser den Ton, dann verfällt der Funkspruch.
    if (context.state !== 'running') return silence()
    output = context.createGain()
    output.connect(bus('voice'))
    const transmission: Transmission = { clips, scene: scene.filter((s) => !!s), rotor, approach: near(), handheld: !line.speaker.control, ambience: gainOf(volumes.ambience) }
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
  if (!all) return
  const { voice, scene } = speakerOf(all, text, speaker.mission)
  const clips = clipsFor(all, text, speaker.control ? 'c' : voice)
  if (!clips.length) return
  if (urgent) silence()
  if (queue.length >= MAX_WAITING) return
  queue.push({ clips, speaker, scene: speaker.control || !speaker.ambience ? [] : scene })
  if (queue.length === 1) void next()
}

function tone(context: AudioContext) {
  const own = sampleOf('call')
  if (own) playSample(own, bus('call'))
  else callTone(context, bus('call'))
}

/** Ein Fahrzeug möchte sprechen. Bis der Spieler annimmt, bleibt es bei diesem Ton. */
export function playCall() {
  const context = audio()
  const asked = Date.now()
  // Ohne Eingabe des Nutzers wartet der Browser, dann käme später alles auf einmal.
  void context.resume().then(() => Date.now() - asked < 1000 && tone(context))
}
