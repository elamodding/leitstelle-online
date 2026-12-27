import { defineStore } from 'pinia'
import { computed, ref, shallowRef, watch } from 'vue'
import { useGame } from './game'
import { useGuide } from './guide'
import { useSecond } from './second'
import { viewedPlayer } from './lib/api'
import { arrange, dropTarget, float, looseSize, move, normalize, only, raise, resize, revealed, slotsOf, spread, stretch, type Rect, type Splitter, WINDOWS } from './lib/layout'
import type { Layout, WindowKey, Zone } from './lib/types'

const SAVE_MS = 500
const RETRY_MS = 10_000
/** Ab dieser Breite stehen die Fenster nebeneinander, darunter gibt es Reiter. */
const WIDE = '(min-width: 1200px)'

/** Anordnung der Fenster. Gespeichert wird im Konto, damit sie auf jedem Gerät gilt. */
export const useLayout = defineStore('layout', () => {
  const game = useGame()
  const guide = useGuide()
  const second = useSecond()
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
  /** Bis zur ersten Wache zeigt die Einführung nur die Karte. Ohne sie braucht es die Fenster zum Bauen. */
  const blank = computed(() => game.simple && !guide.own.length && (guide.running || !!game.me?.settings.setup))
  /** In der einfachen Ansicht kommt der Funk erst mit der ersten Meldung dazu und der Chat mit einem Verbund. */
  const windows = computed<WindowKey[]>(() => blank.value || !second.parts.lists ? [] : WINDOWS.map((w) => w.key)
    .filter((key) => !game.simple || (key === 'radio' ? game.radio.length > 0 : key === 'chat' ? !!game.alliance : true)))
  /** Fenster stehen fest: in der Einführung und solange die Karte in einem anderen Fenster ist. */
  const fixed = computed(() => guided.value || !second.parts.map)
  const shown = computed(() => {
    const all = guided.value ? revealed(layout.value) : layout.value
    return windows.value.length < WINDOWS.length ? only(all, windows.value) : all
  })

  /** Gerade gezogenes Fenster mit seinem Ziel. */
  const drag = ref<{ key: WindowKey; x: number; y: number; rect: Rect; target?: { zone: Zone; index: number } }>()
  const isFloating = (key: WindowKey) => second.parts.map && shown.value.floating.some((f) => f.key === key)
  const arrangement = computed(() => {
    const { width, height } = stage.value
    if (!second.parts.map) return spread(windows.value, width, height)
    const d = drag.value
    // Ein freies Fenster folgt dem Zeiger, ein angedocktes bleibt bis zum Loslassen stehen.
    return arrange(d && isFloating(d.key) ? float(shown.value, d.key, d.rect, width, height) : shown.value, width, height)
  })
  /** So groß wäre das gezogene Fenster an der neuen Stelle. */
  const preview = computed(() => {
    const d = drag.value
    if (!d) return undefined
    if (!d.target) return isFloating(d.key) ? undefined : d.rect
    return arrange(move(shown.value, d.key, d.target.zone, d.target.index), stage.value.width, stage.value.height).windows[d.key]
  })

  /** @param grip Abstand des Zeigers von der linken oberen Ecke des Fensters */
  function dragTo(key: WindowKey, x: number, y: number, grip: { x: number; y: number }) {
    const { width, height } = stage.value
    const now = arrange(shown.value, width, height).windows[key]
    if (!now) return
    const size = looseSize(now, isFloating(key), height)
    const rect = {
      ...size,
      x: Math.round(Math.max(0, Math.min(x - grip.x, width - size.width))), y: Math.round(Math.max(0, Math.min(y - grip.y, height - size.height))),
    }
    drag.value = { key, x, y, rect, target: dropTarget(shown.value, key, x, y, width, height) }
  }
  function drop() {
    const d = drag.value
    drag.value = undefined
    if (!d) return
    if (!d.target) return change(float(layout.value, d.key, d.rect, stage.value.width, stage.value.height))
    const { zone, index } = d.target
    // Fenster, die gerade nicht zu sehen sind, zählen für die Stelle nicht mit.
    const before = shown.value[zone].filter((s) => s.key !== d.key)[index]
    const at = layout.value[zone].filter((s) => s.key !== d.key).findIndex((s) => s.key === before?.key)
    change(move(layout.value, d.key, zone, at < 0 ? Infinity : at))
  }
  function toggle(key: WindowKey) {
    const next = normalize(layout.value)
    for (const slot of slotsOf(next)) if (slot.key === key) slot.collapsed = !slot.collapsed
    change(next)
  }
  const isCollapsed = (key: WindowKey) => second.parts.map && slotsOf(shown.value).some((s) => s.key === key && s.collapsed)
  /** @param from Anordnung zu Beginn des Ziehens, `delta` zählt ab dort */
  const resizeFrom = (from: Layout, splitter: Splitter, delta: number) => change(resize(from, splitter, delta, stage.value.width, stage.value.height, only(from, windows.value)))
  const stretchFrom = (from: Layout, key: WindowKey, edges: string, dx: number, dy: number) => change(stretch(from, key, edges, dx, dy, stage.value.width, stage.value.height))
  const front = (key: WindowKey) => { if (!guided.value) change(raise(layout.value, key)) }
  /** Verschiebt ein freies Fenster um einige Pixel, für die Bedienung mit der Tastatur. */
  function nudge(key: WindowKey, dx: number, dy: number) {
    const { width, height } = stage.value
    const rect = arrange(layout.value, width, height).windows[key]!
    change(float(layout.value, key, { ...rect, x: Math.max(0, Math.min(rect.x + dx, width - rect.width)), y: Math.max(0, Math.min(rect.y + dy, height - rect.height)) }, width, height))
  }
  /** Löst ein Fenster ohne Ziehen aus seiner Spalte und legt es in die Mitte. */
  function release(key: WindowKey) {
    const { width, height } = stage.value
    const size = { width: Math.min(380, width), height: Math.round(height * 0.5) }
    change(float(move(layout.value, key, 'left'), key, { ...size, x: Math.round((width - size.width) / 2), y: Math.round((height - size.height) / 3) }, width, height))
  }

  return { windows, isFloating, stretchFrom, front, nudge, release, layout, shown, stage, wide, guided, fixed, drag, arrangement, preview, change, dragTo, drop, toggle, isCollapsed, resizeFrom }
})
