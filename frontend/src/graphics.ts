import { computed, ref } from 'vue'
import { useGame } from './game'
import { api } from './lib/api'
import type { GraphicsOverview, PackContent } from './lib/types'

const overview = ref<GraphicsOverview>()
let owner: number | undefined
const busy = ref(false)
/** Ungespeicherte Packs. Sie überstehen auch, dass ein Notruf das Fenster ersetzt. */
export const packDrafts = new Map<number, { name: string; description: string; content: PackContent }>()

/** Eigene Packs, Bilder und die Gestaltung der Wachen. Jede Änderung antwortet mit dem neuen Gesamtstand. */
export function useGraphics() {
  const game = useGame()

  async function load() {
    if (owner !== game.me?.id) overview.value = undefined
    owner = game.me?.id
    const loaded = await game.attempt(api.graphics)
    if (loaded) overview.value = loaded
  }

  /** Führt eine Änderung aus. Auch wenn die Live-Verbindung fehlt, stimmt die Karte danach. */
  async function run<T extends GraphicsOverview | { overview: GraphicsOverview }>(action: () => Promise<T>): Promise<T | undefined> {
    if (busy.value) return undefined
    busy.value = true
    const result = await game.attempt(action)
    busy.value = false
    if (!result) return undefined
    overview.value = 'overview' in result ? result.overview : result
    void game.loadDesigns()
    return result
  }

  /** Was sich für Konto und Wachen auswählen lässt. */
  const usable = computed(() => [
    ...(overview.value?.packs ?? []).map((p) => ({ id: p.id, name: p.name })),
    ...(overview.value?.adopted ?? []).map((p) => ({ id: p.id, name: `${p.name} von ${p.author}` })),
  ])

  return { overview, busy, usable, load, run }
}
