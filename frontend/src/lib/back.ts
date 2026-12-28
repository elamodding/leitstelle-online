import { onBeforeUnmount, watch } from 'vue'

/**
 * Zurück-Taste und Wischgeste schließen das oberste Fenster, statt das Spiel zu verlassen.
 * Für jedes offene Fenster liegt ein Eintrag im Verlauf des Browsers. Schließt man eins über den Knopf, bleibt sein Eintrag
 * für das nächste liegen: Ihn zurückzunehmen dauert, und ein Fenster, das sofort danach aufgeht, verlöre seinen eigenen.
 */
interface Layer { close: () => void }
const layers: Layer[] = []
/** Der Admin-Bereich und die Websites haben eigene Adressen für ihre Seiten, dort gilt der Verlauf des Browsers. */
let active = false
let depth = 0

const depthOf = (state: unknown) => Number((state as { layer?: number } | null)?.layer) || 0
function reserve() {
  if (!active) return
  while (depth < layers.length) history.pushState({ ...(history.state as object | null), layer: ++depth }, '')
}
function back(event: PopStateEvent) {
  const now = depthOf(event.state)
  const backwards = now < depth
  depth = now
  // Immer nur eins, egal wie viele Einträge noch von geschlossenen Fenstern übrig sind.
  if (backwards) layers.at(-1)?.close()
  // Will ein Fenster offen bleiben, braucht es wieder einen Eintrag.
  setTimeout(reserve)
}

/** Einmal beim Start des Spiels. Gibt zurück, womit es endet. */
export function startBack() {
  active = true
  depth = depthOf(history.state)
  window.addEventListener('popstate', back)
  reserve()
  return () => {
    active = false
    window.removeEventListener('popstate', back)
  }
}

export function openLayer(close: () => void) {
  const layer = { close }
  layers.push(layer)
  reserve()
  return () => {
    const at = layers.indexOf(layer)
    if (at >= 0) layers.splice(at, 1)
  }
}

/** Für Menüs und Zustände, die nur an- und ausgehen. */
export function useBack(open: () => boolean, close: () => void) {
  let leave: (() => void) | undefined
  watch(open, (now) => {
    leave?.()
    leave = now ? openLayer(close) : undefined
  }, { immediate: true })
  onBeforeUnmount(() => leave?.())
}
