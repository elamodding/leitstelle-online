/** Echte Wachen und Schulen aus OpenStreetMap, die sich auf der Karte hervorheben lassen. */
import type { FeatureCollection } from 'geojson'
import L from 'leaflet'
import { onBeforeUnmount, reactive, ref, watch } from 'vue'
import { api } from './api'
import { buildingIcon, orgIcon } from './icons'
import type { Org, RealStationGroup } from './types'

interface Kind {
  key: RealStationGroup
  name: string
  one: string
  color: string
  /** Zeichen eines Gebäudes, sonst das der Organisation. */
  icon?: string
  org: Org
  iconZoom?: number
}
/** Alle Arten von Wachen, die es im Spiel gibt, nach Bereichen wie im Fenster „Ebenen“. */
export const REAL_GROUPS: { name: string; kinds: Kind[] }[] = [
  { name: 'Feuerwehr', kinds: [
    { key: 'fire', name: 'Feuerwachen', one: 'Feuerwache', color: '--org-fire', org: 'fire' },
    { key: 'ftz', name: 'Feuerwehrtechnische Zentren', one: 'Feuerwehrtechnisches Zentrum', color: '--org-fire', icon: 'station-ftz', org: 'fire' },
  ] },
  { name: 'Rettungsdienst', kinds: [
    { key: 'ems', name: 'Rettungswachen', one: 'Rettungswache', color: '--org-ems', org: 'ems' },
    { key: 'doctor', name: 'Notarztstandorte', one: 'Notarztstandort', color: '--org-ems', icon: 'station-doctor', org: 'ems' },
    { key: 'air', name: 'Luftrettung', one: 'Luftrettung', color: '--org-ems', icon: 'station-air', org: 'ems' },
    { key: 'aid', name: 'Ortsverbände Rettungsdienst', one: 'Ortsverband Rettungsdienst', color: '--org-ems', icon: 'station-seg', org: 'ems' },
    { key: 'care', name: 'Notfallseelsorge', one: 'Notfallseelsorge', color: '--org-ems', icon: 'station-care', org: 'ems' },
    { key: 'hospital', name: 'Krankenhäuser', one: 'Krankenhaus', color: '--org-ems', icon: 'hospital', org: 'ems' },
    { key: 'control', name: 'Leitstellen', one: 'Leitstelle', color: '--real-control', icon: 'control', org: 'ems' },
  ] },
  { name: 'Polizei und Zoll', kinds: [
    { key: 'police', name: 'Landespolizei', one: 'Polizeiwache', color: '--org-police', org: 'police' },
    { key: 'riot', name: 'Bereitschaftspolizei', one: 'Bereitschaftspolizei', color: '--org-police', icon: 'station-riot', org: 'police' },
    { key: 'police-air', name: 'Polizeihubschrauber', one: 'Polizeihubschrauberstaffel', color: '--org-police', icon: 'station-air', org: 'police' },
    { key: 'police-water', name: 'Wasserschutzpolizei', one: 'Wasserschutzpolizei', color: '--org-police', org: 'water' },
    { key: 'federal-police', name: 'Bundespolizei', one: 'Bundespolizei', color: '--org-federal-police', org: 'federal-police' },
    { key: 'customs', name: 'Zoll', one: 'Zoll', color: '--org-customs', org: 'customs' },
    { key: 'balm', name: 'BALM', one: 'BALM', color: '--org-customs', icon: 'station-balm', org: 'customs' },
  ] },
  { name: 'THW und weitere', kinds: [
    { key: 'thw', name: 'THW', one: 'THW', color: '--org-thw', org: 'thw' },
    { key: 'water', name: 'Wasserrettung', one: 'Wasserrettung', color: '--org-water', org: 'water' },
    { key: 'mountain', name: 'Bergrettung', one: 'Bergrettung', color: '--org-mountain', org: 'mountain' },
    { key: 'sea', name: 'Seenotrettung', one: 'Seenotrettung', color: '--org-sea', org: 'sea' },
    { key: 'bundeswehr', name: 'Bundeswehr', one: 'Bundeswehr', color: '--org-bundeswehr', org: 'bundeswehr' },
    { key: 'eod', name: 'Kampfmittelräumdienst', one: 'Kampfmittelräumdienst', color: '--org-eod', org: 'eod' },
    { key: 'towing', name: 'Abschleppdienste', one: 'Abschleppdienst', color: '--org-towing', org: 'towing' },
  ] },
  { name: 'Schulen', kinds: [
    { key: 'academy', name: 'Schulen für Einsatzkräfte', one: 'Schule für Einsatzkräfte', color: '--real-academy', icon: 'school', org: 'fire' },
    // In einer Großstadt gibt es Hunderte davon.
    { key: 'school', name: 'Alle übrigen Schulen', one: 'Schule', color: '--real-school', icon: 'school', org: 'fire', iconZoom: 14 },
  ] },
]
export const REAL_STATIONS = REAL_GROUPS.flatMap((g) => g.kinds)
export type RealStation = [lat: number, lon: number, name: string]

const STORED = 'realStations'
/** Ab dieser Zoomstufe werden aus den Punkten Zeichen mit Namen. */
const ICON_ZOOM = 11
/** Gekippt reicht der Blick viel weiter, dort bleiben es länger Punkte. */
const ICON_ZOOM_TILTED = 13
const TILE = 256
/** Rasterweite in Grad, damit eine Kachel nicht alle Wachen durchgehen muss. */
const CELL = 0.5

/** Wachen nach Rasterzelle. */
export function sortIntoCells(stations: RealStation[]): Map<string, RealStation[]> {
  const cells = new Map<string, RealStation[]>()
  for (const station of stations) {
    const key = `${Math.floor(station[0] / CELL)}:${Math.floor(station[1] / CELL)}`
    const cell = cells.get(key)
    if (cell) cell.push(station)
    else cells.set(key, [station])
  }
  return cells
}
export function within(cells: Map<string, RealStation[]>, south: number, west: number, north: number, east: number): RealStation[] {
  const found: RealStation[] = []
  for (let y = Math.floor(south / CELL); y <= Math.floor(north / CELL); y++) {
    for (let x = Math.floor(west / CELL); x <= Math.floor(east / CELL); x++) {
      for (const s of cells.get(`${y}:${x}`) ?? []) if (s[0] >= south && s[0] <= north && s[1] >= west && s[1] <= east) found.push(s)
    }
  }
  return found
}

/**
 * Was angezeigt wird, merkt sich das Gerät. Anfangs ist alles aus.
 * @param pick Klick auf eine Wache, falsch, wenn dafür gerade nichts ausgewählt wird
 * @param tilted läuft gerade die 3D-Karte?
 */
export function useRealStations(map: () => L.Map | undefined, pick: (at: { lat: number; lon: number }) => boolean, tilted: () => boolean) {
  const stored = (localStorage.getItem(STORED) ?? '').split(',')
  const shown = reactive(Object.fromEntries(REAL_STATIONS.map(({ key }) => [key, stored.includes(key)])) as Record<RealStationGroup, boolean>)
  const failed = ref(false)
  /** Arten, die der Server noch nicht eingelesen hat. */
  const missing = ref<RealStationGroup[]>([])
  const known = new Map<RealStationGroup, Map<string, RealStation[]>>()
  const loading = new Set<RealStationGroup>()
  const markers = L.layerGroup()
  const active = () => REAL_STATIONS.filter(({ key }) => shown[key] && known.has(key))
  /** Aus der Nähe werden aus den Punkten einer Art Zeichen. */
  const near = (zoom: number, kind: (typeof REAL_STATIONS)[number]) => zoom >= Math.max(tilted() ? ICON_ZOOM_TILTED : ICON_ZOOM, kind.iconZoom ?? 0)
  const far = () => active().filter((kind) => !near(map()?.getZoom() ?? 0, kind))
  /** Arten, die gerade als Punkte gezeichnet sind. */
  let dotted = ''

  const colorOf = (name: string) => getComputedStyle(document.documentElement).getPropertyValue(name).trim()

  const Dots = L.GridLayer.extend({
    /** Dieselben Punkte für den Boden der 3D-Karte. */
    spots: (): FeatureCollection => ({
      type: 'FeatureCollection',
      features: far().flatMap(({ key, color }) => [...known.get(key)!.values()].flat().map(([lat, lon]) => (
        { type: 'Feature' as const, geometry: { type: 'Point' as const, coordinates: [lon, lat] }, properties: { color: colorOf(color) } }))),
    }),
    redraw(this: L.GridLayer) {
      this.fire('spots')
      return L.GridLayer.prototype.redraw.call(this)
    },
    createTile(coords: L.Coords) {
      const tile = document.createElement('canvas')
      const scale = Math.min(2, window.devicePixelRatio || 1)
      tile.width = tile.height = TILE * scale
      const context = tile.getContext('2d')
      const on = map()
      if (!context || !on) return tile
      context.scale(scale, scale)
      const radius = coords.z >= 9 ? 5 : coords.z >= 7 ? 3 : 2
      const corner = L.point(coords.x, coords.y).multiplyBy(TILE)
      const nw = on.unproject(corner.subtract([radius, radius]), coords.z)
      const se = on.unproject(corner.add([TILE + radius, TILE + radius]), coords.z)
      for (const { key, color } of far()) {
        context.fillStyle = colorOf(color)
        context.strokeStyle = '#fff'
        for (const [lat, lon] of within(known.get(key)!, se.lat, nw.lng, nw.lat, se.lng)) {
          const p = on.project([lat, lon], coords.z).subtract(corner)
          context.beginPath()
          context.arc(p.x, p.y, radius, 0, 2 * Math.PI)
          context.fill()
          if (radius > 2) context.stroke()
        }
      }
      return tile
    },
  }) as unknown as new (options: L.GridLayerOptions) => L.GridLayer
  let dots: L.GridLayer | undefined
  /** Bereich, für den die Zeichen schon stehen. */
  let drawn: { bounds: L.LatLngBounds; zoom: number; tilted: boolean } | undefined
  onBeforeUnmount(() => (dots = undefined))

  async function load(key: RealStationGroup) {
    if (known.has(key) || loading.has(key)) return
    loading.add(key)
    try {
      const stations = await api.realStations(key)
      missing.value = missing.value.filter((k) => k !== key)
      if (stations.length) known.set(key, sortIntoCells(stations))
      else missing.value.push(key)
      failed.value = false
    } catch {
      failed.value = true
    } finally {
      loading.delete(key)
    }
    dots?.redraw()
    drawn = undefined
    draw()
  }

  function draw() {
    const on = map()
    if (!on || !dots) return
    // Beim Mitfahren rückt die Karte in jedem Bild ein Stück.
    if (drawn?.zoom === on.getZoom() && drawn.tilted === tilted() && drawn.bounds.contains(on.getBounds())) return
    drawn = undefined
    markers.clearLayers()
    const points = far().map((k) => k.key).join()
    const shownNear = active().filter((kind) => near(on.getZoom(), kind))
    if (!points) dots.remove()
    else if (!on.hasLayer(dots)) dots.addTo(on)
    else if (points !== dotted) dots.redraw()
    dotted = points
    if (!shownNear.length) return
    const view = on.getBounds().pad(0.3)
    drawn = { bounds: view, zoom: on.getZoom(), tilted: tilted() }
    for (const { key, one, color, icon, org } of shownNear) {
      for (const [lat, lon, name] of within(known.get(key)!, view.getSouth(), view.getWest(), view.getNorth(), view.getEast())) {
        const symbol = icon ? buildingIcon(icon, org) : orgIcon(org)
        const text = document.createElement('span')
        text.textContent = name || one
        const marker = L.marker([lat, lon], {
          icon: L.divIcon({ className: '', html: `<div class="real-station" style="--org: var(${color})">${symbol}</div>`, iconSize: [26, 26] }), alt: name || one, pane: 'real-signs',
        }).bindTooltip(text, { direction: 'top', offset: [0, -14] })
        marker.on('click', () => {
          if (!pick({ lat, lon })) marker.openTooltip()
        }).addTo(markers)
      }
    }
  }

  /** Einmal aufrufen, sobald die Karte steht. */
  function start() {
    const on = map()
    if (!on) return
    // Unter eigenen Wachen und Einsätzen, Klicks gehen durch.
    const pane = on.createPane('real-stations')
    pane.style.zIndex = '420'
    pane.style.pointerEvents = 'none'
    dots = new Dots({ pane: 'real-stations', tileSize: TILE })
    // Die Zeichen aus der Nähe lassen sich anklicken, liegen aber ebenfalls darunter.
    on.createPane('real-signs').style.zIndex = '590'
    markers.addTo(on)
    on.on('moveend', draw)
    refresh()
  }
  function refresh() {
    for (const { key } of REAL_STATIONS) if (shown[key]) void load(key)
    dots?.redraw()
    drawn = undefined
    draw()
  }
  watch(shown, () => {
    localStorage.setItem(STORED, REAL_STATIONS.filter((k) => shown[k.key]).map((k) => k.key).join())
    refresh()
  })

  /** Alle Wachen auf einmal, die vielen gewöhnlichen Schulen schaltet jeder selbst zu. */
  function showAll(on: boolean) {
    for (const { key } of REAL_STATIONS) if (!on || key !== 'school') shown[key] = on
  }

  return { shown, failed, missing, start, showAll }
}
