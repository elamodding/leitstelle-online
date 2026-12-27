/** Grenzen der Bundesländer, Landkreise und kreisfreien Städte auf der Karte. */
import L from 'leaflet'
import { reactive, ref, watch, type Ref } from 'vue'
import { api } from './api'
import { decodePath } from './polyline'
import type { BorderKind, Borders } from './types'

export const BORDER_KINDS: { key: BorderKind; name: string }[] = [
  { key: 'STATE', name: 'Bundesländer' },
  { key: 'DISTRICT', name: 'Landkreise' },
  { key: 'CITY', name: 'Kreisfreie Städte' },
]

/** Ab dieser Zoomstufe ist Platz für die Namen. */
const LABEL_ZOOM: Record<BorderKind, number> = { STATE: 6, DISTRICT: 9, CITY: 9 }
const STORED = 'borders'

const style = (kind: BorderKind, dark: boolean): L.PolylineOptions => ({
  STATE: { color: dark ? '#f2f2f2' : '#2b2b2e', weight: 3, opacity: 0.75 },
  DISTRICT: { color: dark ? '#c9c9cc' : '#5a5a5f', weight: 1.5, opacity: 0.8, dashArray: '6 4' },
  CITY: { color: dark ? '#ff6b70' : '#b8101a', weight: 1.8, opacity: 0.85 },
})[kind]

/** Was angezeigt wird, merkt sich das Gerät. Anfangs ist alles aus. */
export function useBorders(map: () => L.Map | undefined, dark: Ref<boolean>) {
  const stored = (localStorage.getItem(STORED) ?? '').split(',')
  const shown = reactive({ STATE: stored.includes('STATE'), DISTRICT: stored.includes('DISTRICT'), CITY: stored.includes('CITY') })
  const failed = ref(false)
  /** Der Server hat die Kreise noch nicht eingelesen. */
  const incomplete = ref(false)
  const lines = new Map<BorderKind, L.Polyline>()
  const labels = new Map<BorderKind, L.LayerGroup>()
  const renderer = L.canvas({ padding: 0.3, pane: 'borders' })
  let loading = false

  async function load() {
    if (loading || lines.size) return
    loading = true
    failed.value = false
    try {
      build(await api.borders())
    } catch {
      failed.value = true
    } finally {
      loading = false
    }
    draw()
  }

  function build(data: Borders) {
    const paths = data.lines.map((l) => ({ kinds: l.kinds.split(' '), points: decodePath(l.path) }))
    incomplete.value = !data.regions.some((r) => r.kind === 'DISTRICT')
    for (const { key } of BORDER_KINDS) {
      lines.set(key, L.polyline(paths.filter((p) => p.kinds.includes(key)).map((p) => p.points), { ...style(key, dark.value), renderer, interactive: false, smoothFactor: 1.5 }))
      labels.set(key, L.layerGroup(data.regions.filter((r) => r.kind === key).map((r) => {
        const text = document.createElement('span')
        text.textContent = r.name
        return L.marker([r.lat, r.lon], { icon: L.divIcon({ className: `border-label ${key.toLowerCase()}`, html: text, iconSize: [0, 0] }), interactive: false, keyboard: false, pane: 'borders' })
      })))
    }
  }

  function draw() {
    const on = map()
    if (!on) return
    for (const { key } of BORDER_KINDS) {
      const line = lines.get(key)
      const names = labels.get(key)
      if (!line || !names) continue
      if (shown[key]) line.addTo(on)
      else line.remove()
      if (shown[key] && on.getZoom() >= LABEL_ZOOM[key]) names.addTo(on)
      else names.remove()
    }
  }

  /** Einmal aufrufen, sobald die Karte steht. */
  function start() {
    const on = map()
    if (!on) return
    // Über den Kacheln, unter Wegen, Kreisen und Symbolen.
    const pane = on.createPane('borders')
    pane.style.zIndex = '350'
    pane.style.pointerEvents = 'none'
    on.on('zoomend', draw)
    if (Object.values(shown).some(Boolean)) void load()
  }

  watch(shown, () => {
    localStorage.setItem(STORED, BORDER_KINDS.filter((k) => shown[k.key]).map((k) => k.key).join())
    if (Object.values(shown).some(Boolean)) void load()
    draw()
  })
  watch(dark, () => lines.forEach((line, key) => line.setStyle(style(key, dark.value))))

  return { shown, failed, incomplete, start }
}
