import L from 'leaflet'
import { MAX_ZOOM, TILE_ZOOM } from './rig'

/** Die Grundkarte. Über der letzten Kachelstufe vergrößert Leaflet die Bilder. */
export const groundTiles = () => L.tileLayer('/tiles/{z}/{x}/{y}.png', {
  maxZoom: MAX_ZOOM,
  maxNativeZoom: TILE_ZOOM,
  attribution: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende',
})
