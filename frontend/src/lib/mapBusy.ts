import type L from 'leaflet'
import { readonly, ref } from 'vue'

const busy = ref(false)
/** Gerade wird die Karte verschoben oder gezoomt. Dann ruht alles, was nur schön aussieht, und die Leistung gehört der Karte. */
export const mapBusy = readonly(busy)

/** Nach dem Loslassen gleitet die Karte noch aus, und oft folgt gleich der nächste Griff. */
const CALM_MS = 400
export function watchMapBusy(map: L.Map) {
  let timer: ReturnType<typeof setTimeout> | undefined
  const start = () => {
    clearTimeout(timer)
    timer = undefined
    busy.value = true
  }
  // Eine laufende Uhr beginnt nicht von vorn: Beim Verfolgen eines Fahrzeugs endet ständig eine Bewegung.
  const end = () => {
    timer ??= setTimeout(() => {
      timer = undefined
      busy.value = false
    }, CALM_MS)
  }
  map.on('dragstart zoomstart', start)
  map.on('moveend zoomend', end)
  map.on('unload', () => {
    clearTimeout(timer)
    busy.value = false
  })
}
