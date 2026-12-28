/**
 * 3D-Ansicht der Karte. Sie liegt unter der flachen Karte: Boden, Gelände und Gebäude zeichnet MapLibre, alle Zeichen,
 * Hinweise und Menüs bleiben die von Leaflet und werden nur an ihre Stelle im Raum gesetzt. So kann die 3D-Karte alles, was die
 * flache kann. Diese Datei lädt der Browser erst beim Einschalten.
 */
import 'maplibre-gl/dist/maplibre-gl.css'
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?worker&url'
import type { Feature, FeatureCollection } from 'geojson'
import L from 'leaflet'
import { Map as GlMap, setWorkerUrl, type CanvasSourceSpecification, type GeoJSONSource, type StyleSpecification } from 'maplibre-gl'
import { circlePoints, isAhead, type Eye } from './space'

setWorkerUrl(workerUrl)

export interface SceneOptions {
  dark: boolean
  terrain: boolean
  /** Weniger Bildpunkte und keine geglätteten Kanten, für schwächere Geräte. */
  lean: boolean
  tiles: L.TileLayer
  /** Liegt dieses Zeichen auf der Straße und dreht sich mit ihr? Alle anderen stehen aufrecht zum Betrachter. */
  lies: (marker: L.Marker) => boolean
  /** Wurde inzwischen wieder ausgeschaltet oder die Karte verlassen? */
  stale: () => boolean
  /** Das Gerät hat die 3D-Ansicht aufgegeben. */
  lost: () => void
  turned: (bearing: number) => void
}

export interface Scene {
  /** Setzt alle Zeichen an ihre Stelle, einmal je Bild. */
  place: () => void
  follow: (at: L.LatLng) => void
  bearing: () => number
  bounds: () => L.LatLngBounds
  north: () => void
  dark: (on: boolean) => void
  terrain: (on: boolean) => void
  close: () => void
}

/** Leaflet rechnet mit Kacheln von 256 Bildpunkten, MapLibre mit 512. */
const ZOOM_SHIFT = 1
const SYNC_MS = 400
/** Richtung Horizont reicht die Szene sehr weit. Zeichen stehen höchstens so viele Kartenbreiten entfernt. */
const FAR = 1.5
/** Zeichen kurz vor dem Bildrand stehen schon. */
const EDGE = 0.1
const CITY_WAIT_MS = 4000
const MAX_PITCH = 70
const SOURCES = '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende, Gebäude: <a href="https://openfreemap.org" target="_blank" rel="noopener">OpenFreeMap</a> © <a href="https://openmaptiles.org" target="_blank" rel="noopener">OpenMapTiles</a>, Gelände: <a href="https://github.com/tilezen/joerd/blob/master/docs/attribution.md" target="_blank" rel="noopener">Tilezen</a>'

const NOTHING: FeatureCollection = { type: 'FeatureCollection', features: [] }

/** Farben der Kacheln umkehren wie auf der flachen dunklen Karte. */
const ground = (dark: boolean) => dark
  ? { 'raster-brightness-min': 0.86, 'raster-brightness-max': 0.08, 'raster-hue-rotate': 180, 'raster-saturation': -0.45 }
  : { 'raster-brightness-min': 0, 'raster-brightness-max': 1, 'raster-hue-rotate': 0, 'raster-saturation': 0 }
const walls = (dark: boolean) => (dark ? '#4a4a50' : '#e6e0d8')
const sky = (dark: boolean) => dark
  ? { 'sky-color': '#0d0d10', 'horizon-color': '#2a2a30', 'fog-color': '#1d1d1f', 'sky-horizon-blend': 0.6, 'horizon-fog-blend': 0.6, 'fog-ground-blend': 0.8 }
  : { 'sky-color': '#a9b8c2', 'horizon-color': '#e8e6e1', 'fog-color': '#e8e6e1', 'sky-horizon-blend': 0.6, 'horizon-fog-blend': 0.6, 'fog-ground-blend': 0.8 }

/** Der Anbieter legt jeden Stand der Karte unter einem eigenen Namen ab. Ohne ihn gibt es keine Gebäude, der Rest geht trotzdem. */
async function cityTiles(): Promise<string | undefined> {
  const response = await fetch('/stadt.json', { signal: AbortSignal.timeout(CITY_WAIT_MS) }).catch(() => undefined)
  if (!response?.ok) return undefined
  const { tiles } = (await response.json().catch(() => ({}))) as { tiles?: string[] }
  const state = tiles?.[0]?.match(/\/planet\/(\w+)\/\{z\}/)?.[1]
  return state && `${location.origin}/stadt/${state}/{z}/{x}/{y}.pbf`
}

function styleOf(dark: boolean, city: string | undefined): StyleSpecification {
  const relief = { type: 'raster-dem' as const, tiles: [`${location.origin}/relief/{z}/{x}/{y}.png`], encoding: 'terrarium' as const, tileSize: 256, maxzoom: 13 }
  return {
    version: 8,
    sources: {
      karte: { type: 'raster', tiles: [`${location.origin}/tiles/{z}/{x}/{y}.png`], tileSize: 256, maxzoom: 18 },
      relief,
      schatten: relief,
      grenzen: { type: 'geojson', data: NOTHING },
      wege: { type: 'geojson', data: NOTHING },
      punkte: { type: 'geojson', data: NOTHING },
      ...(city ? { stadt: { type: 'vector' as const, tiles: [city], maxzoom: 14 } } : {}),
    },
    sky: sky(dark),
    layers: [
      { id: 'grund', type: 'background', paint: { 'background-color': dark ? '#1d1d1f' : '#dcd9d3' } },
      { id: 'karte', type: 'raster', source: 'karte', paint: { ...ground(dark), 'raster-fade-duration': 150 } },
      { id: 'schatten', type: 'hillshade', source: 'schatten', paint: { 'hillshade-exaggeration': 0.25, 'hillshade-shadow-color': '#26221c' } },
      ...(['grenzen', 'wege'] as const).flatMap((source) => [
        { id: `${source}-flaeche`, type: 'fill' as const, source, filter: ['has', 'fill'] as never, paint: { 'fill-color': ['get', 'fill'] as never, 'fill-opacity': ['get', 'fillOpacity'] as never } },
        ...[false, true].map((dashed) => ({
          id: `${source}-linie${dashed ? '-gestrichelt' : ''}`, type: 'line' as const, source,
          filter: ['all', ['has', 'color'], ['==', ['get', 'dashed'], dashed]] as never,
          layout: { 'line-join': 'round' as const, 'line-cap': dashed ? 'butt' as const : 'round' as const },
          paint: { 'line-color': ['get', 'color'] as never, 'line-width': ['get', 'width'] as never, 'line-opacity': ['get', 'opacity'] as never, ...(dashed ? { 'line-dasharray': [3, 2] } : {}) },
        })),
      ]),
      {
        id: 'punkte', type: 'circle' as const, source: 'punkte',
        paint: { 'circle-color': ['get', 'color'] as never, 'circle-radius': ['step', ['zoom'], 2, 6, 3, 8, 5] as never, 'circle-stroke-color': '#fff', 'circle-stroke-width': ['step', ['zoom'], 0, 6, 1] as never },
      },
      ...(city ? [{
        id: 'gebaeude', type: 'fill-extrusion' as const, source: 'stadt', 'source-layer': 'building', minzoom: 13,
        filter: ['!=', ['get', 'hide_3d'], true] as never,
        paint: {
          'fill-extrusion-color': walls(dark),
          'fill-extrusion-height': ['coalesce', ['get', 'render_height'], 6] as never,
          'fill-extrusion-base': ['coalesce', ['get', 'render_min_height'], 0] as never,
          'fill-extrusion-opacity': 0.92,
        },
      }] : []),
    ],
  }
}

/** Was Leaflet zeichnet, aber nicht nach außen zeigt. */
type Hidden = {
  _icon?: HTMLElement
  _container?: HTMLElement
  _source?: L.Layer
  _getMapPanePos: () => L.Point
  _updatePosition: () => void
  _getCenterOffset?: (at: L.LatLng) => L.Point
  _tryAnimatedZoom?: () => boolean
  _project?: () => void
  _update?: () => void
  _updatePath?: () => void
}
/** Schichten aus lauter Punkten, die in 3D der Boden zeichnet. */
export type SpotLayer = L.Layer & { spots: () => FeatureCollection }
const inside = (value: unknown) => value as Hidden
const noop = () => {}

export async function openScene(flat: L.Map, element: HTMLElement, options: SceneOptions): Promise<Scene | undefined> {
  const city = await cityTiles()
  if (options.stale()) return
  const start = flat.getCenter()
  const touch = window.matchMedia('(pointer: coarse)').matches
  const sharpest = options.lean ? 1 : touch ? 1.5 : 2
  const gl = new GlMap({
    container: element, style: styleOf(options.dark, city), center: [start.lng, start.lat], zoom: flat.getZoom() - ZOOM_SHIFT,
    pitch: 55, maxPitch: MAX_PITCH, minZoom: 5, maxZoom: 19, maxBounds: [[0, 44], [21, 58]], attributionControl: false,
    // Auf dem Handy kosten feinere Bildpunkte mehr, als man sieht.
    pixelRatio: Math.min(window.devicePixelRatio, sharpest), canvasContextAttributes: { antialias: !touch && !options.lean }, locale: { 'Map.Title': 'Karte in 3D' },
  })

  const markers = new Set<L.Marker>()
  const overlays = new Set<L.Layer>()
  const paths = { grenzen: new Set<L.Path>(), wege: new Set<L.Path>() }
  const circles = new Set<L.Circle>()
  const dirty = { grenzen: true, wege: true }
  const shapes = new WeakMap<L.Path, Feature['geometry']>()
  let circleState = ''
  let ready = false
  let following = false
  let closed = false

  /* Flache Karte und Szene zeigen immer denselben Ort. */
  let syncing = false
  let flatZoom = flat.getZoom()
  let lastSync = 0
  /** Bewegt gerade die flache Karte die Szene? Dann darf die Szene nicht zurückwirken. */
  let leading = false
  const flatPixel = () => flat.getPixelBounds().getCenter()
  const flatCenter = () => flat.unproject(flatPixel())
  function sync() {
    if (leading) return
    const { lng, lat } = gl.getCenter()
    syncing = true
    flat.setView([lat, lng], Math.round(gl.getZoom() + ZOOM_SHIFT), { reset: true } as L.ZoomPanOptions)
    flatZoom = flat.getZoom()
    syncing = false
    lastSync = performance.now()
    place()
  }
  const syncSometimes = () => performance.now() - lastSync > SYNC_MS && sync()
  function onFlatMove() {
    if (syncing) return
    const zoomed = flat.getZoom() !== flatZoom
    flatZoom = flat.getZoom()
    if (zoomed) gl.easeTo({ center: flatCenter(), zoom: flatZoom - ZOOM_SHIFT, duration: 500 })
    else {
      leading = true
      gl.jumpTo({ center: flatCenter() })
      leading = false
    }
  }

  /* Alles, was auf der flachen Karte liegt oder dazukommt. */
  const groupOf = (path: L.Path) => (path.options.pane === 'borders' || isMask(path) ? 'grenzen' : 'wege')
  /** Linien und Flächen zeichnet der Boden. Leaflet soll sie bei jedem Schritt nicht noch einmal ausrechnen. */
  const rest = (path: L.Path) => Object.assign(inside(path), { _project: noop, _update: noop, _updatePath: noop })
  function wake(path: L.Path) {
    for (const key of ['_project', '_update', '_updatePath'] as const) delete inside(path)[key]
  }
  let spots: SpotLayer | undefined
  const drawSpots = () => ready && !closed && (gl.getSource('punkte') as GeoJSONSource).setData(spots?.spots() ?? NOTHING)
  function setSpots(layer: SpotLayer | undefined) {
    spots?.off('spots', drawSpots)
    spots = layer?.on('spots', drawSpots)
    drawSpots()
  }

  function add(layer: L.Layer) {
    if ('spots' in layer) setSpots(layer as SpotLayer)
    else if (layer instanceof L.Marker) markers.add(layer)
    else if (layer instanceof L.Popup || layer instanceof L.Tooltip) overlays.add(layer)
    else if (layer instanceof L.ImageOverlay) void addImage(layer)
    else if (layer instanceof L.Path) {
      const group = groupOf(layer)
      paths[group].add(layer)
      dirty[group] = true
      rest(layer)
      if (layer instanceof L.Circle) circles.add(layer)
    }
  }
  function remove(layer: L.Layer) {
    if ('spots' in layer) setSpots(undefined)
    else if (layer instanceof L.Marker) markers.delete(layer)
    else if (layer instanceof L.ImageOverlay) removeImage(layer)
    else if (layer instanceof L.Path) {
      for (const group of ['grenzen', 'wege'] as const) if (paths[group].delete(layer)) dirty[group] = true
      circles.delete(layer as L.Circle)
      wake(layer)
    } else overlays.delete(layer)
  }
  const onAdd = (e: L.LayerEvent) => add(e.layer)
  const onRemove = (e: L.LayerEvent) => remove(e.layer)

  /** Abdeckung: Die Bilder kommen über eine Zeichenfläche, eine Daten-Adresse dürfte MapLibre hier nicht laden. */
  const images = new Set<L.ImageOverlay>()
  const imageId = (layer: L.ImageOverlay) => `bild-${L.stamp(layer)}`
  async function addImage(layer: L.ImageOverlay) {
    images.add(layer)
    const picture = layer.getElement()
    if (!picture || !ready) return
    await picture.decode().catch(() => undefined)
    const id = imageId(layer)
    if (closed || !images.has(layer) || gl.getSource(id)) return
    const canvas = document.createElement('canvas')
    canvas.width = picture.naturalWidth
    canvas.height = picture.naturalHeight
    canvas.getContext('2d')!.drawImage(picture, 0, 0)
    const b = layer.getBounds()
    const [west, east, north, south] = [b.getWest(), b.getEast(), b.getNorth(), b.getSouth()]
    const source: CanvasSourceSpecification = { type: 'canvas', canvas, animate: false, coordinates: [[west, north], [east, north], [east, south], [west, south]] }
    gl.addSource(id, source as never)
    gl.addLayer({ id, type: 'raster', source: id, paint: { 'raster-opacity': 0.6, 'raster-resampling': 'nearest', 'raster-fade-duration': 0 } }, 'grenzen-flaeche')
  }
  function removeImage(layer: L.ImageOverlay) {
    images.delete(layer)
    if (closed || !gl.getSource(imageId(layer))) return
    gl.removeLayer(imageId(layer))
    gl.removeSource(imageId(layer))
  }

  function featureOf(path: L.Path): Feature {
    let geometry = shapes.get(path)
    if (path instanceof L.Circle) {
      const { lat, lng } = path.getLatLng()
      geometry = { type: 'Polygon', coordinates: [circlePoints(lat, lng, path.getRadius())] }
    } else if (!geometry) {
      geometry = ((path as L.Polyline).toGeoJSON(6) as Feature).geometry
      shapes.set(path, geometry)
    }
    const o = path.options
    const filled = o.fill ?? (path instanceof L.Polygon || path instanceof L.CircleMarker)
    return {
      type: 'Feature', geometry,
      properties: {
        ...(o.stroke === false ? {} : { color: o.color ?? '#e3121b', width: o.weight ?? 3, opacity: o.opacity ?? 1 }), dashed: !!o.dashArray,
        ...(filled ? { fill: o.fillColor ?? o.color, fillOpacity: o.fillOpacity ?? 0.2 } : {}),
      },
    }
  }

  function drawPaths() {
    const state = [...circles].map((c) => `${c.getLatLng().lat},${c.getLatLng().lng},${c.getRadius()}`).join()
    if (state !== circleState) dirty.wege = true
    circleState = state
    for (const group of ['grenzen', 'wege'] as const) {
      if (!dirty[group]) continue
      dirty[group] = false
      ;(gl.getSource(group) as GeoJSONSource).setData({ type: 'FeatureCollection', features: [...paths[group]].map(featureOf) })
    }
  }

  /** Blick der Kamera, um auszusortieren, was hinter ihr liegt. */
  function eye(): Eye {
    const { lng, lat } = gl.getCenter()
    const { width, height } = gl.getCanvas().getBoundingClientRect()
    const near = gl.unproject([width / 2, height])
    return { lat, lon: lng, bearing: gl.getBearing(), behind: flat.distance([lat, lng], [near.lat, near.lng]) }
  }

  /**
   * Wo und wie ein Zeichen zuletzt stand, ohne Lage bei verborgenen. Steht die Kamera still, bewegen sich nur die, die selbst fahren.
   * Leaflet schreibt die Lage auch bei gleichem Ort neu und vergisst dabei die Neigung, deshalb zählt sie mit.
   */
  const placed = new WeakMap<L.Marker, { at: L.LatLng; icon: HTMLElement; pose?: string }>()
  let view = ''
  let settled = false
  const unsettle = () => (settled = false)

  function place() {
    if (!ready || closed) return
    drawPaths()
    const { lng, lat } = gl.getCenter()
    const { x: left, y: top } = inside(flat)._getMapPanePos()
    const { width, height } = gl.getCanvas()
    const now = [lng, lat, gl.getZoom(), gl.getBearing(), gl.getPitch(), left, top, width, height].join()
    const still = settled && now === view
    view = now
    settled = true
    const from = eye()
    const seen = bounds().pad(EDGE)
    const lying = ` rotateX(${gl.getPitch().toFixed(1)}deg) rotateZ(${(-from.bearing).toFixed(1)}deg)`
    for (const marker of markers) {
      const icon = inside(marker)._icon
      if (!icon) continue
      const at = marker.getLatLng()
      const last = placed.get(marker)
      if (still && last?.icon === icon && last.at.equals(at, 0) && (last.pose ?? icon.style.transform) === icon.style.transform) continue
      const visible = seen.contains(at) && isAhead(from, at.lat, at.lng)
      const visibility = visible ? '' : 'hidden'
      if (icon.style.visibility !== visibility) icon.style.visibility = visibility
      if (!visible) {
        placed.set(marker, { at, icon })
        continue
      }
      ;(marker as unknown as { update: () => void }).update()
      if (options.lies(marker)) icon.style.transform += lying
      placed.set(marker, { at, icon, pose: icon.style.transform })
    }
    for (const overlay of overlays) {
      const { _source: source, _container: box } = inside(overlay)
      // Die Beschriftung verschwindet mit ihrem Zeichen.
      if (box && source) box.style.visibility = inside(source)._icon?.style.visibility ?? ''
      inside(overlay)._updatePosition()
    }
  }

  const bounds = () => {
    const b = gl.getBounds()
    const far = L.latLngBounds(flat.unproject(flat.getPixelBounds().getBottomLeft()), flat.unproject(flat.getPixelBounds().getTopRight())).pad(FAR)
    return L.latLngBounds(
      [Math.max(b.getSouth(), far.getSouth()), Math.max(b.getWest(), far.getWest())],
      [Math.min(b.getNorth(), far.getNorth()), Math.min(b.getEast(), far.getEast())])
  }

  /** Ein Mausrad über einem Zeichen soll auch zoomen. */
  function passWheel(e: WheelEvent) {
    if ((e.target as Element).closest('.leaflet-popup, .leaflet-control')) return
    e.preventDefault()
    gl.getCanvas().dispatchEvent(new WheelEvent('wheel', e))
  }

  /** Dicke der Fahrzeuge: Ihr Rand zeigt auf dem Bildschirm immer nach unten, egal wie die Karte gedreht ist. */
  function thicken() {
    const angle = (gl.getBearing() * Math.PI) / 180
    const depth = gl.getZoom() + ZOOM_SHIFT >= 15 ? Math.sin((gl.getPitch() * Math.PI) / 180) * 1.6 : 0
    const box = flat.getContainer()
    box.style.setProperty('--depth-x', `${(-Math.sin(angle) * depth).toFixed(2)}px`)
    box.style.setProperty('--depth-y', `${(Math.cos(angle) * depth).toFixed(2)}px`)
    box.classList.toggle('deep', depth > 0.3)
  }

  const handlers = [flat.dragging, flat.scrollWheelZoom, flat.doubleClickZoom, flat.touchZoom, flat.boxZoom, flat.keyboard]

  try {
    await new Promise<void>((resolve, reject) => {
      gl.once('style.load', () => resolve())
      // Ohne eine einzige Kachel meldet MapLibre trotzdem einen fertigen Stil, ein Fehler hier heißt: keine Grafikkarte.
      gl.once('webglcontextlost', () => reject(new Error('Die Grafikkarte macht nicht mit.')))
    })
  } catch (e) {
    gl.remove()
    throw e
  }
  if (options.stale()) {
    gl.remove()
    return
  }
  if (options.terrain) gl.setTerrain({ source: 'relief', exaggeration: 1 })

  // Ab hier rechnet Leaflet mit den Orten der Szene: Zeichen, Hinweise, Menüs und das Ziehen folgen von selbst.
  flat.latLngToLayerPoint = (at) => {
    const { lat, lng } = L.latLng(at)
    const { x, y } = gl.project([lng, lat])
    return L.point(x, y).subtract(inside(flat)._getMapPanePos())
  }
  flat.layerPointToLatLng = (point) => {
    const { x, y } = L.point(point).add(inside(flat)._getMapPanePos())
    const { lat, lng } = gl.unproject([x, y])
    return L.latLng(lat, lng)
  }
  // Sprünge und Schwenks rechnet die flache Karte weiter in ihren eigenen Bildpunkten, die Szene fährt hinterher.
  inside(flat)._getCenterOffset = (at) => flat.project(at).subtract(flatPixel())
  inside(flat)._tryAnimatedZoom = () => false
  // Was im Bild ist, entscheidet die Szene: Sie zeigt nach hinten mehr als die flache Karte.
  flat.getBounds = bounds
  // Leaflet holt ein angeklicktes Zeichen ins Bild. In 3D ist es das schon, und ein Schwenk ließe den Klick ins Leere gehen.
  flat.panInside = (at) => (bounds().pad(EDGE).contains(at) ? flat : flat.panTo(at))
  handlers.forEach((h) => h?.disable())
  options.tiles.remove()
  flat.attributionControl?.addAttribution(SOURCES)
  ready = true
  flat.eachLayer(add)
  flat.on({ layeradd: onAdd, layerremove: onRemove, move: onFlatMove, viewreset: unsettle })
  flat.getContainer().addEventListener('wheel', passWheel, { passive: false })

  gl.on('render', () => gl.isMoving() && place())
  gl.on('move', syncSometimes)
  gl.on('moveend', () => (following ? syncSometimes() : sync()))
  // Nachgeladene Berge heben die Zeichen an.
  gl.on('data', (e) => 'sourceId' in e && e.sourceId === 'relief' && unsettle())
  gl.on('pitch', thicken)
  gl.on('zoom', thicken)
  gl.on('rotate', () => {
    thicken()
    options.turned(gl.getBearing())
  })
  gl.on('dragstart', () => flat.fire('dragstart'))
  const pass = (type: string) => (e: { lngLat: { lat: number; lng: number } }) => flat.fire(type, { latlng: L.latLng(e.lngLat.lat, e.lngLat.lng) })
  gl.on('click', (e) => {
    flat.closePopup()
    pass('click')(e)
  })
  gl.on('mousemove', pass('mousemove'))
  gl.on('webglcontextlost', options.lost)
  // Einzelne fehlende Kacheln sind kein Grund für eine Meldung.
  gl.on('error', (e) => console.debug('3D-Karte:', e.error?.message))
  thicken()
  sync()
  place()

  return {
    place: () => gl.isMoving() || place(),
    follow(at) {
      // Wer gerade zoomt oder dreht, wird nicht unterbrochen.
      if (gl.isZooming() || gl.isRotating()) return
      following = true
      gl.jumpTo({ center: [at.lng, at.lat] })
      following = false
      place()
    },
    bearing: () => gl.getBearing(),
    bounds,
    north: () => gl.easeTo({ bearing: 0, pitch: 55 }),
    dark(on) {
      for (const [key, value] of Object.entries(ground(on))) gl.setPaintProperty('karte', key as 'raster-saturation', value)
      gl.setPaintProperty('grund', 'background-color', on ? '#1d1d1f' : '#dcd9d3')
      if (gl.getLayer('gebaeude')) gl.setPaintProperty('gebaeude', 'fill-extrusion-color', walls(on))
      gl.setSky(sky(on))
      dirty.grenzen = true
    },
    terrain(on) {
      gl.setTerrain(on ? { source: 'relief', exaggeration: 1 } : null)
      unsettle()
    },
    close() {
      const { lng, lat } = gl.getCenter()
      const zoom = Math.round(gl.getZoom() + ZOOM_SHIFT)
      closed = true
      flat.off({ layeradd: onAdd, layerremove: onRemove, move: onFlatMove, viewreset: unsettle })
      spots?.off('spots', drawSpots)
      for (const group of Object.values(paths)) group.forEach(wake)
      const box = flat.getContainer()
      box.removeEventListener('wheel', passWheel)
      box.classList.remove('deep')
      for (const marker of markers) {
        const icon = inside(marker)._icon
        if (icon) icon.style.visibility = ''
      }
      // Ohne die eigenen gelten wieder die Rechnungen von Leaflet.
      for (const key of ['latLngToLayerPoint', 'layerPointToLatLng', 'getBounds', 'panInside'] as const) delete (flat as Partial<L.Map>)[key]
      for (const key of ['_getCenterOffset', '_tryAnimatedZoom'] as const) delete inside(flat)[key]
      handlers.forEach((h) => h?.enable())
      flat.attributionControl?.removeAttribution(SOURCES)
      gl.remove()
      options.tiles.addTo(flat)
      // Alles neu ausrechnen, sonst stünden Zeichen und Linien noch dort, wo sie in 3D waren.
      flat.setView([lat, lng], zoom, { reset: true } as L.ZoomPanOptions)
    },
  }
}

/** Die Verdunkelung um Deutschland ändert sich nie und gehört zu den Grenzen. */
const isMask = (path: L.Path) => path instanceof L.Polygon && !(path instanceof L.Rectangle) && path.options.fillColor === '#000'
