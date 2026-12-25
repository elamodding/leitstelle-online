import { defineStore } from 'pinia'
import { computed, ref, shallowRef, watch } from 'vue'
import { useGame } from './game'
import { useGuide } from './guide'
import { viewedPlayer } from './lib/api'
import { arrange, dropTarget, move, normalize, resize, revealed, type Splitter } from './lib/layout'
import type { Layout, WindowKey, Zone } from './lib/types'

const SAVE_MS = 500
const RETRY_MS = 10_000
/** Ab dieser Breite stehen die Fenster nebeneinander, darunter gibt es Reiter. */
const WIDE = '(min-width: 1200px)'

/** Anordnung der Fenster. Gespeichert wird im Konto, damit sie auf jedem Gerät gilt. */
export const useLayout = defineStore('layout', () => {
  const game = useGame()
  const guide = useGuide()
  const layout = shallowRef<Layout>(normalize(game.me?.settings.layout))
  const stage = ref({ width: 1200, height: 800 })
  const query = window.matchMedia(WIDE)
  const wide = ref(query.matches)
  query.addEventListener('change', (e) => (wide.value = e.matches))

  const same = (a: Layout, b: Layout) => JSON.stringify(a) === JSON.stringify(b)
  let timer: ReturnType<typeof setTimeout> | undefined
  let saving = false

  async function save() {
    timer = undefined
    saving = true
    const sent = layout.value
    // Ohne Meldung bei einem Fehler, der nächste Versuch kommt von selbst.
    const saved = game.connected && await game.saveSettings({ layout: sent }).then(() => true, () => false)
    saving = false
    if (saved && sent === layout.value) game.unsaved.delete('layout')
    else if (game.unsaved.has('layout')) timer = setTimeout(save, saved ? SAVE_MS : RETRY_MS)
  }
  function change(next: Layout) {
    if (same(next, layout.value)) return
    layout.value = next
    // In der Leseansicht gehört das Konto jemand anderem, die Anordnung gilt dann nur für diese Seite.
    if (viewedPlayer) return
    game.unsaved.add('layout')
    if (saving) return
    clearTimeout(timer)
    timer = setTimeout(save, SAVE_MS)
  }
  // Ein anderes Konto oder ein anderes Gerät hat eine neue Anordnung. Eigene, noch nicht gespeicherte Änderungen gehen vor.
  watch(() => [game.me?.id, game.me?.settings.layout] as const, ([id, saved], [oldId]) => {
    if (id !== oldId) {
      clearTimeout(timer)
      timer = undefined
      game.unsaved.delete('layout')
    } else if (viewedPlayer || game.unsaved.has('layout')) return
    const next = normalize(saved)
    if (!same(next, layout.value)) layout.value = next
  })

  /** Während der Einführung ist jedes erklärte Fenster offen, die eigene Anordnung bleibt unverändert gespeichert. */
  const guided = computed(() => guide.running || !!guide.lesson)
  const shown = computed(() => (guided.value ? revealed(layout.value) : layout.value))

  /** Gerade gezogenes Fenster mit seinem Ziel. */
  const drag = ref<{ key: WindowKey; x: number; y: number; target?: { zone: Zone; index: number } }>()
  const arrangement = computed(() => arrange(shown.value, stage.value.width, stage.value.height))
  /** So groß wäre das gezogene Fenster an der neuen Stelle. */
  const preview = computed(() => {
    const d = drag.value
    if (!d?.target) return undefined
    return arrange(move(shown.value, d.key, d.target.zone, d.target.index), stage.value.width, stage.value.height).windows[d.key]
  })

  function dragTo(key: WindowKey, x: number, y: number) {
    drag.value = { key, x, y, target: dropTarget(shown.value, key, x, y, stage.value.width, stage.value.height) }
  }
  function drop() {
    const d = drag.value
    drag.value = undefined
    if (d?.target) change(move(layout.value, d.key, d.target.zone, d.target.index))
  }
  function toggle(key: WindowKey) {
    const next = normalize(layout.value)
    for (const slot of [...next.left, ...next.right, ...next.bottom]) if (slot.key === key) slot.collapsed = !slot.collapsed
    change(next)
  }
  const isCollapsed = (key: WindowKey) => [...shown.value.left, ...shown.value.right, ...shown.value.bottom].some((s) => s.key === key && s.collapsed)
  /** @param from Anordnung zu Beginn des Ziehens, `delta` zählt ab dort */
  const resizeFrom = (from: Layout, splitter: Splitter, delta: number) => change(resize(from, splitter, delta, stage.value.width, stage.value.height))

  return { layout, shown, stage, wide, guided, drag, arrangement, preview, change, dragTo, drop, toggle, isCollapsed, resizeFrom }
})
