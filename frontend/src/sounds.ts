import { computed, ref } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import { bus, playSample, setSamples, type Sample } from './lib/sound'
import { cut, RATE, soundUrl, type SoundState } from './lib/soundpack'
import type { PackSound, SoundsOverview } from './lib/types'

/** So viele Töne bleiben geladen, beim Stöbern in der Galerie kämen sonst immer mehr dazu. */
const KEEP_BUFFERS = 30
const buffers = new Map<string, Promise<AudioBuffer>>()
/** Ein Kontext nur zum Umrechnen braucht im Gegensatz zum Abspielen keine Eingabe des Nutzers. */
const offline = () => new OfflineAudioContext(1, 1, RATE)

async function buffer(id: string): Promise<AudioBuffer> {
  let loading = buffers.get(id)
  if (!loading) {
    loading = fetch(soundUrl(id)).then(async (r) => {
      if (!r.ok) throw new Error(`Ton ${id} fehlt`)
      return offline().decodeAudioData(await r.arrayBuffer())
    })
    buffers.set(id, loading)
    if (buffers.size > KEEP_BUFFERS) buffers.delete(buffers.keys().next().value!)
    loading.catch(() => buffers.delete(id))
  }
  return loading
}

const sampleFor = async ({ file, volume }: PackSound): Promise<Sample> => ({ buffer: await buffer(file), gain: volume / 100 })

let loads = 0
/** Holt die Töne des gewählten Packs. Fehlt einer, klingt nur der wie üblich. @return ob alle da sind */
export async function loadSamples(): Promise<boolean> {
  const id = ++loads
  const { content } = await api.activeSounds()
  let complete = true
  const all = async (part: Record<string, PackSound>) => new Map((await Promise.all(Object.entries(part).map(
    async ([key, sound]) => [key, await sampleFor(sound).catch(() => void (complete = false))] as const))).filter((e): e is [string, Sample] => !!e[1]))
  const [sounds, horns] = await Promise.all([all(content.sounds), all(content.horns)])
  if (id === loads) setSamples({ sounds, horns })
  return complete || id !== loads
}

let stopPreview: (() => void) | undefined
let previews = 0
/** Probehören. Das nächste löst das vorige ab. */
export function preview(sound: Sample) {
  previews++
  stopPreview?.()
  const stop = playSample(sound, bus('master'))
  stopPreview = () => {
    stopPreview = undefined
    // Schon zu Ende: Anhalten ist dann harmlos.
    stop()
  }
}
export function endPreview() {
  previews++
  stopPreview?.()
}
export async function previewFile(id: string, volume = 100) {
  // Noch im Klick, später verweigert der Browser den Ton.
  bus('master')
  const asked = ++previews
  const sample = await sampleFor({ file: id, volume })
  // Inzwischen geschlossen oder etwas anderes gewählt.
  if (asked === previews) preview(sample)
}
export function previewSamples(samples: Float32Array, gain = 1) {
  const made = new AudioBuffer({ length: Math.max(1, samples.length), sampleRate: RATE })
  made.copyToChannel(samples as Float32Array<ArrayBuffer>, 0)
  preview({ buffer: made, gain })
}

/** Mehr als die ersten zehn Minuten einer Aufnahme braucht niemand, um einen kurzen Ton daraus zu schneiden. */
const MAX_READ = 600
/** Liest eine Aufnahme ein, die der Browser versteht, und rechnet sie auf das Format des Spiels um. */
export async function decode(file: File): Promise<Float32Array> {
  const decoded = await offline().decodeAudioData(await file.arrayBuffer())
  return cut(Array.from({ length: decoded.numberOfChannels }, (_, i) => decoded.getChannelData(i)), 0, Math.min(MAX_READ, decoded.duration))
}

const overview = ref<SoundsOverview>()
let owner: number | undefined
const busy = ref(false)
/** Ungespeicherte Packs mit dem Stand, auf dem sie beruhen. Sie überstehen auch, dass ein Notruf das Fenster ersetzt. */
export const soundDrafts = new Map<number, SoundState & { base: SoundState & { updatedAt: string } }>()

/** Eigene Soundpacks und Töne. Jede Änderung antwortet mit dem neuen Gesamtstand. */
export function useSounds() {
  const game = useGame()

  async function load() {
    if (owner !== game.me?.id) overview.value = undefined
    owner = game.me?.id
    const loaded = await game.attempt(api.sounds)
    if (loaded) overview.value = loaded
    return loaded
  }

  async function run<T extends SoundsOverview | { overview: SoundsOverview }>(action: () => Promise<T>): Promise<T | undefined> {
    if (busy.value) return undefined
    busy.value = true
    const result = await game.attempt(action)
    busy.value = false
    if (!result) return undefined
    overview.value = 'overview' in result ? result.overview : result
    void game.loadSounds()
    return result
  }

  const usable = computed(() => [
    ...(overview.value?.packs ?? []).map((p) => ({ id: p.id, name: p.name })),
    ...[...(overview.value?.shared ?? []), ...(overview.value?.adopted ?? [])].map((p) => ({ id: p.id, name: `${p.name} von ${p.author}` })),
  ])
  /** Töne, die sich in einem Pack verwenden lassen. Bei dem eines anderen sind das nur die des Packs. */
  const filesFor = (pack: number) => overview.value?.shared.find((p) => p.id === pack)?.files ?? overview.value?.files ?? []

  return { overview, busy, usable, filesFor, load, run }
}
