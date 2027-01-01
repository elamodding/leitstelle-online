<script setup lang="ts">
import L from 'leaflet'
import '@/lib/flatMarkers'
import '@/lib/lightLayers'
import { nudge } from '@/lib/smoothZoom'
import 'leaflet.markercluster'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, useTemplateRef, watch } from 'vue'
import germanyUrl from '@seed/geo/germany.geojson?url'
import { isUnfinished, missionRadius } from '@/lib/construction'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { useLayout } from '@/layout'
import { useClinics, useSites } from '@/lists'
import { api } from '@/lib/api'
import { BORDER_KINDS, useBorders } from '@/lib/borders'
import { REAL_GROUPS, REAL_STATIONS, useRealStations } from '@/lib/realStations'
import { bandOf, cornerOf, COVERAGE_COLORS, MAX_COVERAGE_MINUTES, TILE, tilesOf } from '@/lib/coverage'
import { formatDuration, formatKm, formatNumber } from '@/lib/format'
import { LOADED, loadingAt, type Loading } from '@/lib/container'
import { imageUrl, isNight, pictureHtml, pictureOf, tallness } from '@/lib/graphics'
import { buildingIcon, carIcon, FLIGHT_SVG, orgIcon, TRANSFER_CAR } from '@/lib/icons'
import { besideRail } from '@/lib/flyout'
import { isMajor, PHASE_LABEL, phaseOf, type MissionPhase } from '@/lib/mission'
import { isStill } from '@/lib/motion'
import { ORGS } from '@/lib/orgs'
import { dotLayer, isCrowded, type Dot } from '@/lib/dots'
import { crowd, frameGap, isDue, isLean, quality } from '@/lib/quality'
import { MAX_ZOOM, partsOf, poseRig, RIDE_ZOOM, type Rig, rigOf, vehicleScaleAt } from '@/lib/rig'
import { secondRole } from '@/lib/second'
import type { Scene } from '@/lib/scene'
import { relative } from '@/lib/space'
import { isStranded } from '@/lib/restock'
import { exactRoutes, visibleDeviation, within } from '@/lib/exactRoutes'
import { driveAt, isEmergency, poseAt, type Drive } from '@/lib/route'
import { hornSample, type Sample } from '@/lib/sound'
import { HORN_ZOOM, hornOf, hornVolume, sound, type Horn } from '@/lib/siren'
import { watchMapBusy } from '@/lib/mapBusy'
import { groundTiles } from '@/lib/tiles'
import { pull, type Tow } from '@/lib/trailer'
import type { Building, BuildingType, ClinicTrip, Coverage, Mission, Muster, Org, Vehicle } from '@/lib/types'
import { musterOf } from '@/lib/volunteers'
import CoverageControl from './CoverageControl.vue'
import UiIcon from './UiIcon.vue'

const emit = defineEmits<{ place: [position: { lat: number; lon: number }] }>()

const game = useGame()
const guide = useGuide()
const container = useTemplateRef<HTMLDivElement>('container')
const wrapper = useTemplateRef<HTMLDivElement>('wrapper')
const layout = useLayout()
const fullscreen = ref(false)
/** Am großen Bildschirm sitzt der Knopf in der Seitenleiste. Im Vollbild, am Handy und im zweiten Fenster gibt es sie nicht, dort bleibt er auf der Karte. */
const docked = computed(() => layout.wide && !secondRole && !fullscreen.value)
const layerBox = useTemplateRef<HTMLElement>('layerBox')
const layerPlace = ref<Record<string, string>>({})
function arrangeLayers() {
  const button = docked.value ? document.querySelector<HTMLElement>('.rail [data-guide~="layers"]') : null
  layerPlace.value = button && layerBox.value ? besideRail(button, layerBox.value) : {}
}
watch([() => game.layerMenu, docked], ([open], [before]) => open && void nextTick(() => {
  arrangeLayers()
  // Das Menü hängt am Ende der Seite, mit der Tastatur wäre es sonst kaum zu erreichen.
  if (!before && !fullscreen.value) layerBox.value?.focus()
}))
function closeLayers() {
  game.layerMenu = false
  document.querySelector<HTMLElement>(docked.value ? '.rail [data-guide~="layers"]' : '.map [data-guide~="layers"]')?.focus()
}
const noteFullscreen = () => (fullscreen.value = document.fullscreenElement === wrapper.value)
onMounted(() => {
  document.addEventListener('fullscreenchange', noteFullscreen)
  window.addEventListener('resize', arrangeLayers)
})
onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', noteFullscreen)
  window.removeEventListener('resize', arrangeLayers)
})
/** Fahrzeuge der anderen Mitglieder: alle, nur die in freigegebenen Einsätzen oder keine. */
type MemberMode = 'always' | 'shared' | 'off'
const storedMode = localStorage.getItem('memberVehicles')
const memberMode = ref<MemberMode>(storedMode === 'shared' || storedMode === 'off' ? storedMode : 'always')
/** Ohne die gemeinsame Karte meldet der Server andere Fahrzeuge nur zu freigegebenen Einsätzen. */
const onlyShared = computed(() => memberMode.value === 'shared' || !game.has('allianceMap'))
/** Ausgeschaltete Ebenen bleiben auch beim nächsten Besuch aus. */
const LAYER_KEYS = ['buildings', 'hospitals', 'schools', 'missions', 'alliance', 'vehicles', 'traffic', 'sites', 'memberBuildings', 'memberVehicles'] as const
const hidden = (localStorage.getItem('hiddenLayers') ?? '').split(',')
const visible = reactive(Object.fromEntries(LAYER_KEYS.map((key) => [key, !hidden.includes(key)])) as Record<(typeof LAYER_KEYS)[number], boolean>)
const coverage = reactive({ shown: false, minutes: Math.min(MAX_COVERAGE_MINUTES, game.limits.responseMinutes), org: '' as Org | '', loading: false, empty: false, failed: false })

const { shown: borders, failed: bordersFailed, missing: bordersMissing, start: startBorders } = useBorders(() => map, computed(() => game.darkMap))

/** Beim Bauen setzt ein Klick auf eine echte Wache den Bauplatz genau dorthin. */
const { shown: realStations, failed: realStationsFailed, missing: realStationsMissing, start: startRealStations, showAll: showRealStations } = useRealStations(() => map, (at) => {
  if (!game.placing || practicing.value) return false
  choose(L.latLng(at.lat, at.lon))
  return true
}, () => deep.value)

const GERMANY = L.latLngBounds([47.2, 5.8], [55.1, 15.1])
let map: L.Map
let tiles: L.TileLayer
let frame = 0
let observer: ResizeObserver | undefined
const layers = {
  buildings: L.layerGroup(),
  hospitals: L.layerGroup(),
  /** Eigene Schulen, die des Verbunds und die des Teams. */
  schools: L.layerGroup(),
  missions: missionCluster(),
  /** Einsätze anderer Mitglieder und Großlagen. */
  alliance: missionCluster(),
  vehicles: L.layerGroup(),
  traffic: L.layerGroup(),
  sites: L.layerGroup(),
  memberBuildings: L.layerGroup(),
  memberVehicles: L.layerGroup(),
}
/** `home`: Ebene, auf der das Zeichen liegt, solange es im Bild ist. */
type LookMarker = L.Marker & { look?: string; home?: L.LayerGroup }
const buildingMarkers = new Map<number, LookMarker>()
const schoolMarkers = new Map<number, LookMarker>()
const stagingMarkers = new Map<number, LookMarker>()
const containerMarkers = new Map<number, LookMarker>()
const postMarkers = new Map<number, LookMarker>()
const memberMarkers = new Map<number, LookMarker>()
type MissionMarker = L.Marker & { look?: string; phase?: MissionPhase }
const missionMarkers = new Map<number, MissionMarker>()
/** Flüchtende Wagen. Solange einer fährt, steht er für seinen Einsatz. */
const flightLayer = L.layerGroup()
const flightMarkers = new Map<number, VehicleMarker>()
/** `heading` läuft der Fahrtrichtung weich hinterher. */
type VehicleMarker = L.Marker & { heading?: number; tow?: Tow; rig?: Rig; air?: boolean; org?: Org; shown?: boolean; rest?: number }
let vehicleScale = 1
const vehicleMarkers = new Map<number, VehicleMarker>()
/** Dieses Fahrzeug bleibt in der Kartenmitte. */
const followed = ref<number>()
const follow = reactive({ callsign: '', kmh: 0, emergency: false, arrival: 0 })
let lastFrame = 0
let fresh = false
let lastSlow = 0
const responderLayer = L.layerGroup()
const ambulanceLayer = L.layerGroup()
const ambulances = new Map<VehicleMarker, ClinicTrip>()
const responders = new Map<VehicleMarker, Muster['responders'][number]>()
const coverageLayer = L.layerGroup()
let coverageTimer: ReturnType<typeof setTimeout> | undefined
let coverageRequest = 0
let routeLine: L.Polyline | undefined
/** Genaue Strecken für alles, was aus der Nähe im Bild ist. */
const roads = exactRoutes(api.routes, () => {
  fresh = true
  if (game.selectedVehicleId !== undefined) drawRoute()
})
/** Ab so vielen Metern neben der Straße fällt es bei diesem Zoom auf. */
let roadLimit = visibleDeviation(6)
/** Dort steigt der Notarzt in den Rettungswagen um. */
let meeting: L.Marker | undefined

function missionCluster() {
  return L.markerClusterGroup({
    maxClusterRadius: 34,
    showCoverageOnHover: false,
    // Die Farbe zeigt den dringendsten Einsatz darunter.
    iconCreateFunction: (cluster) => {
      const phases = new Set(cluster.getAllChildMarkers().map((m) => (m as MissionMarker).phase))
      const phase = (['open', 'short', 'enroute', 'working'] as const).find((p) => phases.has(p))
      return icon(`<div class="marker-cluster-count phase-${phase}">${cluster.getChildCount()}</div>`, '', 34)
    },
  })
}

const layerOf = (mission: Mission) =>
  mission.major || mission.ownerId !== game.me?.id ? layers.alliance : layers.missions

function icon(html: string, className: string, size: number) {
  return L.divIcon({ html, className, iconSize: [size, size] })
}

/** Name als Text einsetzen, nie als HTML: Namen kommen von Spielern. */
function label(text: string): HTMLElement {
  const element = document.createElement('span')
  element.textContent = text
  return element
}

onMounted(async () => {
  map = L.map(container.value!, {
    minZoom: 6,
    maxZoom: MAX_ZOOM,
    maxBounds: GERMANY.pad(0.25),
    maxBoundsViscosity: 0.9,
    attributionControl: true,
    // Als SVG läge über der ganzen Karte eine einzige riesige Fläche, die der Browser bei jeder Änderung komplett neu zeichnet.
    preferCanvas: true,
  }).fitBounds(GERMANY)
  tiles = groundTiles().addTo(map)
  map.attributionControl.setPrefix('Leaflet')
  startBorders()
  startRealStations()
  L.control.scale({ imperial: false }).addTo(map)
  eventLayer.addTo(map)
  showLayers()
  map.on('mousemove', (e) => { if (!touch) showReach(e.latlng) })
  map.on('click', (e) => {
    if (practicing.value) return
    if (game.placing) choose(e.latlng)
    else {
      const id = crowded ? dots?.at(e.containerPoint, touch ? 22 : 12) : undefined
      game.selectedVehicleId = id
      if (id !== undefined) L.popup({ closeButton: false, className: 'vehicle-menu', offset: [0, -4] }).setLatLng(e.latlng).setContent(vehicleMenu(id)).openOn(map)
    }
  })
  dots = dotLayer(map)
  const name = L.tooltip({ direction: 'top', offset: [0, -8] })
  map.on('mousemove', (e) => {
    const id = touch || !crowded || game.placing ? undefined : dots?.at(e.containerPoint, 10)
    const vehicle = id === undefined ? undefined : game.findVehicle(id)
    container.value?.classList.toggle('on-dot', !!vehicle)
    if (vehicle) name.setLatLng(e.latlng).setContent(label(nameOf(vehicle))).openOn(map)
    else name.remove()
  })
  map.on('mouseout', () => name.remove())
  // Nach dem Verschieben kann überall etwas ins Bild gerückt sein.
  map.on('move zoomend resize', () => {
    if (!following) moved = true
  })
  // Beim Zoomen ändert sich der Abstand der Punkte, auch mitten in der Bewegung.
  map.on('zoom zoomend resize', () => (fresh = true))
  watchMapBusy(map)
  // Wer die Karte selbst verschiebt, will nicht mehr mitfahren.
  map.on('dragstart', () => (followed.value = undefined))
  map.on('zoom zoomend', scaleVehicles)
  map.on('moveend', () => {
    const { lat, lng } = map.getCenter()
    game.mapCenter = { lat, lon: lng }
    placeSigns()
    if (!following) placeStations()
  })
  scaleVehicles()
  observer = new ResizeObserver(() => map.invalidateSize())
  observer.observe(container.value!)

  showTraffic()
  syncBuildings()
  syncSchools()
  syncStaging()
  syncSites()
  syncContainers()
  syncPosts()
  syncMemberBuildings()
  syncMissions()
  syncVehicles()
  noticeArrivals()
  responderLayer.addTo(layers.vehicles)
  ambulanceLayer.addTo(layers.vehicles)
  flightLayer.addTo(map)
  syncResponders()
  syncAmbulances()
  if (game.buildings.size) {
    map.fitBounds(L.latLngBounds([...game.buildings.values()].map((b) => [b.lat, b.lon])).pad(0.3), { maxZoom: 13 })
  }
  frame = requestAnimationFrame(animate)
  if (deep.value) void showScene()
  await drawMask()
})

onBeforeUnmount(() => {
  cancelAnimationFrame(frame)
  clearInterval(watchdog)
  sound(undefined)
  roads.close()
  clearTimeout(coverageTimer)
  coverageRequest++
  observer?.disconnect()
  closeScene()
  map.remove()
})

/** Dunkelt alles außerhalb Deutschlands ab: ein großes Rechteck mit der Landesfläche als Loch. */
async function drawMask() {
  const response = await fetch(germanyUrl).catch(() => null)
  if (!response?.ok) return
  const feature = (await response.json()) as { geometry: { coordinates: [number, number][][][] } }
  const outer: L.LatLngTuple[] = [[30, -30], [30, 50], [70, 50], [70, -30]]
  const holes = feature.geometry.coordinates.map((polygon) =>
    polygon[0]!.map(([lon, lat]): L.LatLngTuple => [lat, lon]),
  )
  if (!container.value) return
  L.polygon([outer, ...holes], {
    stroke: true, color: '#e3121b', weight: 1, fillColor: '#000', fillOpacity: 0.6, interactive: false,
    // Auf eigener Fläche unter allem anderen: Die Landesgrenze hat Tausende Punkte und ändert sich nie.
    renderer: L.canvas({ padding: 0.3, pane: 'borders' }),
  }).addTo(map)
}

function removeMissing<T>(markers: Map<number, L.Marker>, current: Map<number, T>, layer: L.LayerGroup) {
  for (const [id, marker] of markers) {
    if (!current.has(id)) {
      layer.removeLayer(marker)
      markers.delete(id)
    }
  }
}

/** In diesem Ausschnitt liegen die Wachen auf der Karte. Alle anderen müsste der Browser bei jeder Bewegung mitschieben, ohne dass sie jemand sieht. */
let near: L.LatLngBounds | undefined
function placeStation(marker: LookMarker) {
  const on = deep.value || !near || near.contains(marker.getLatLng())
  if (on !== marker.home?.hasLayer(marker)) {
    if (on) marker.home?.addLayer(marker)
    else marker.home?.removeLayer(marker)
  }
}
function placeStations() {
  near = map.getBounds().pad(0.5)
  for (const markers of [buildingMarkers, memberMarkers, schoolMarkers]) for (const marker of markers.values()) placeStation(marker)
}

function syncBuildings() {
  // Krankenhäuser und Schulen liegen auf eigenen Ebenen. Nach einem Austritt verschwinden auch die Verbundsgebäude.
  for (const [id, marker] of buildingMarkers) {
    if (game.buildings.has(id)) continue
    for (const l of [layers.hospitals, layers.schools, layers.buildings]) l.removeLayer(marker)
    buildingMarkers.delete(id)
  }
  for (const building of game.buildings.values()) {
    const site = isUnfinished(building)
    const type = game.buildingType.get(building.typeId)
    const custom = game.looks.icon(building.userId, building.id, type?.key)
    const look = `${site}|${custom}`
    const old = buildingMarkers.get(building.id)
    if (old?.look === look) continue
    // Nach dem Bau bekommt das Gebäude sein endgültiges Symbol.
    const org = type?.org ?? 'fire'
    const layer = type?.capacity.beds ? layers.hospitals : type?.capacity.classrooms ? layers.schools : layers.buildings
    const finished = !!old && !site && !!old.look?.startsWith('true')
    if (old) for (const l of [layers.hospitals, layers.schools, layers.buildings]) l.removeLayer(old)
    const marker: LookMarker = L.marker([building.lat, building.lon], {
      icon: icon(pinOf(custom, `org-${org}${site ? ' marker-site' : ''}`, type?.icon, org), '', custom ? 36 : 30),
      title: building.name,
    })
      .bindTooltip(label(site ? `${building.name}, im Bau` : building.name), { direction: 'top', offset: [0, -14] })
      .on('click', () => (game.dialog = { kind: 'building', id: building.id }))
    marker.look = look
    buildingMarkers.set(building.id, marker)
    marker.home = layer
    placeStation(marker)
    if (started && (!old || finished)) marker.getElement()?.firstElementChild?.classList.add('marker-built')
  }
}

/** Zeichen eines Gebäudes, mit eigenem Symbol ohne Kasten darum. */
const pinOf = (custom: string | undefined, classes: string, symbol: string | undefined, org: Org) =>
  `<div class="marker-pin marker-building ${classes}${custom ? ' marker-custom' : ''}">${custom ? `<img src="${imageUrl(custom)}" alt="">` : buildingIcon(symbol, org)}</div>`

/** Schulen des Teams, für alle Spieler. */
function syncSchools() {
  const schools = game.world.globalSchools
  for (const [id, marker] of schoolMarkers) {
    if (schools.some((s) => s.id === id)) continue
    layers.schools.removeLayer(marker)
    schoolMarkers.delete(id)
  }
  for (const school of schools) {
    const type = game.buildingType.get(school.typeId)
    const look = [school.name, school.lat, school.lon, school.typeId].join('|')
    const old = schoolMarkers.get(school.id)
    if (old?.look === look) continue
    if (old) layers.schools.removeLayer(old)
    const org = type?.org ?? 'fire'
    const marker: LookMarker = L.marker([school.lat, school.lon], { icon: icon(pinOf(undefined, `marker-global org-${org}`, type?.icon, org), '', 34), title: `${school.name}, für alle Spieler` })
      .bindTooltip(label(`${school.name}, für alle Spieler`), { direction: 'top', offset: [0, -14] })
      .on('click', () => (game.dialog = { kind: 'globalSchools', id: school.id }))
    marker.look = look
    schoolMarkers.set(school.id, marker)
    marker.home = layers.schools
    placeStation(marker)
  }
}

/** Vorgemerkte Bauplätze. Sie lassen sich ziehen. */
const sites = useSites()
const clinics = useClinics()
function syncSites() {
  layers.sites.clearLayers()
  for (const site of sites.data ?? []) {
    const type = game.buildingType.get(site.typeId)
    if (!type) continue
    const marker = L.marker([site.lat, site.lon], { icon: icon(pinOf(undefined, `marker-planned org-${type.org}`, type.icon, type.org), '', 34), draggable: true, title: `${site.name}, geplant` })
      .bindTooltip(label(`${site.name}, geplant`), { direction: 'top', offset: [0, -14] })
      .on('click', () => (game.dialog = { kind: 'site', id: site.id }))
      .on('dragend', () => {
        const at = marker.getLatLng()
        void sites.change(() => api.changeSite(site.id, site.name, at.lat, at.lng)).then((done) => done || syncSites())
      })
    layers.sites.addLayer(marker)
  }
}

/** Eigene Bereitstellungsräume und der globale. Die Zahl zeigt, wie viele eigene Fahrzeuge dort stehen. */
function syncStaging() {
  removeMissing(stagingMarkers, game.stagingAreas, layers.buildings)
  for (const area of game.stagingAreas.values()) {
    const count = [...game.vehicles.values()].filter((v) => v.stagingId === area.id && v.status === 2).length
    const look = [area.name, area.lat, area.lon, count].join('|')
    const old = stagingMarkers.get(area.id)
    if (old?.look === look) continue
    if (old) layers.buildings.removeLayer(old)
    const title = `${area.name}, ${count === 1 ? '1 Fahrzeug steht' : `${count || 'keine'} Fahrzeuge stehen`} bereit`
    const marker: LookMarker = L.marker([area.lat, area.lon], {
      icon: icon(`<div class="marker-pin marker-staging${area.userId ? '' : ' marker-global'}">${buildingIcon('staging', 'fire')}${count ? `<b>${count}</b>` : ''}</div>`, '', 34), title,
    })
      .bindTooltip(label(title), { direction: 'top', offset: [0, -16] })
      .on('click', () => (game.dialog = { kind: 'staging', id: area.id }))
    marker.look = look
    stagingMarkers.set(area.id, marker)
    layers.buildings.addLayer(marker)
  }
}

/** Eigene abgesetzte Abrollbehälter. Stehen mehrere an derselben Stelle, rücken sie nebeneinander. */
function syncContainers() {
  removeMissing(containerMarkers, game.containers, layers.vehicles)
  const spots = new Map<string, number>()
  for (const container of game.containers.values()) {
    const spot = `${container.lat.toFixed(4)},${container.lon.toFixed(4)}`
    const place = spots.get(spot) ?? 0
    spots.set(spot, place + 1)
    const type = game.equipmentType.get(container.typeId)
    const name = type?.shortName ?? 'Abrollbehälter'
    const picture = game.me && pictureOf(game.looks.equipment(game.me.id, container.buildingId, type?.key))
    const look = [container.lat, container.lon, place, name, container.fetchedBy, JSON.stringify(picture)].join('|')
    const old = containerMarkers.get(container.id)
    if (old?.look === look) continue
    if (old) layers.vehicles.removeLayer(old)
    const title = `${name}, ${container.fetchedBy ? 'wird abgeholt' : 'zum Abholen anklicken'}`
    const marker: LookMarker = L.marker([container.lat, container.lon], {
      icon: L.divIcon({ className: 'marker', html: picture ? `<div class="marker-container drawn">${pictureHtml(picture, Math.min(34, 30 / tallness(picture)))}</div>` : '<div class="marker-container"></div>', iconSize: [34, 18], iconAnchor: [17 - place * 38, -14] }), title,
    })
      .bindTooltip(label(title), { direction: 'bottom', offset: [place * 38, 32] })
      .on('click', () => (game.dialog = { kind: 'container', id: container.id }))
    marker.look = look
    containerMarkers.set(container.id, marker)
    layers.vehicles.addLayer(marker)
  }
}

/** Behandlungsplätze stehen als Zelt neben dem Einsatz, auch die der anderen Spieler. */
function syncPosts() {
  const members = new Set(game.alliance?.members.map((m) => m.id))
  const posts = new Map([...game.vehicles.values(), ...[...game.comrades.values()].filter((v) => members.has(v.userId)), ...game.comradeVehicles.values()]
    .filter((v) => v.postAt).map((v) => [v.id, v]))
  removeMissing(postMarkers, posts, layers.vehicles)
  for (const vehicle of posts.values()) {
    const look = [vehicle.lat, vehicle.lon, vehicle.postAt].join('|')
    const old = postMarkers.get(vehicle.id)
    if (old?.look === look) continue
    if (old) layers.vehicles.removeLayer(old)
    // Bei Fahrzeugen anderer steht der Einsatz nicht immer dabei.
    const mission = [...game.missions.values()].find((m) => m.id === vehicle.missionId || m.vehicleIds.includes(vehicle.id))
    const title = `Behandlungsplatz ${vehicle.callsign}${game.isMine(vehicle) ? '' : `, ${mission?.helpers[vehicle.userId] ?? game.memberName(vehicle.userId)}`}`
    const marker: LookMarker = L.marker([vehicle.lat, vehicle.lon], {
      icon: L.divIcon({ className: 'marker', html: '<div class="marker-tent"></div>', iconSize: [34, 28], iconAnchor: [-18, 34] }), title,
    })
      .bindTooltip(label(title), { direction: 'top', offset: [34, -34] })
      .on('click', () => mission && (game.dialog = { kind: 'mission', id: mission.id }))
    marker.look = look
    postMarkers.set(vehicle.id, marker)
    layers.vehicles.addLayer(marker)
  }
}

/** Die Gebäude der anderen Mitglieder sind kleiner und lassen sich nur ansehen. */
function syncMemberBuildings() {
  removeMissing(memberMarkers, game.memberBuildings, layers.memberBuildings)
  for (const building of game.memberBuildings.values()) {
    const owner = game.memberName(building.userId)
    const type = game.buildingType.get(building.typeId)
    const custom = game.looks.icon(building.userId, building.id, type?.key)
    const banner = game.looks.banner(building.userId, building.id, type?.key)
    const look = [building.name, owner, building.lat, building.lon, custom, banner].join('|')
    const old = memberMarkers.get(building.id)
    if (old?.look === look) continue
    if (old) layers.memberBuildings.removeLayer(old)
    const org = type?.org ?? 'fire'
    const marker: LookMarker = L.marker([building.lat, building.lon], {
      icon: icon(pinOf(custom, `marker-member org-${org}`, type?.icon, org), '', custom ? 28 : 22),
      title: `${building.name} (${owner})`,
      zIndexOffset: -200,
    })
      .bindTooltip(label(`${building.name}, ${owner}`), { direction: 'top', offset: [0, -10] })
      .bindPopup(() => {
        const box = document.createElement('div')
        const title = document.createElement('strong')
        title.textContent = building.name
        if (banner) {
          const image = document.createElement('img')
          image.className = 'station-banner'
          image.alt = ''
          image.src = imageUrl(banner)
          box.append(image)
        }
        box.append(title, label(`${type?.name ?? 'Gebäude'} von ${owner}`))
        if (custom || banner) box.append(reportButton(building.userId, owner))
        return box
      }, { closeButton: false, className: 'vehicle-menu', offset: [0, -6] })
    marker.look = look
    memberMarkers.set(building.id, marker)
    marker.home = layers.memberBuildings
    placeStation(marker)
  }
}

/** Die Einsätze vom Anfang stehen einfach da, nur spätere setzen sichtbar auf. */
let started = false

function syncMissions() {
  syncFlights()
  const shown = new Map([...game.shownMissions].filter(([, m]) => !m.flight))
  for (const layer of [layers.missions, layers.alliance]) {
    const markers = new Map([...missionMarkers].filter(([, marker]) => layer.hasLayer(marker)))
    removeMissing(markers, shown, layer)
  }
  for (const id of missionMarkers.keys()) if (!shown.has(id)) missionMarkers.delete(id)
  for (const mission of shown.values()) {
    const phase = phaseOf(mission)
    let marker = missionMarkers.get(mission.id)
    // Beim Abfragen und Klären eines Notrufs ändern sich auch Organisation, Stichwort und Ort.
    const look = [phase, mission.org, mission.keyword, mission.address, mission.lat, mission.lon].join('|')
    if (marker?.look === look) continue
    const text = `${mission.keyword}${mission.address ? `, ${mission.address}` : ''}${mission.call?.state === 'RINGING' ? '' : `: ${PHASE_LABEL[phase]}`}`
    const pin = icon(`<div class="marker-pin marker-mission phase-${phase}${isMajor(mission) ? ' marker-major' : ''}${mission.special ? ' marker-special' : ''}${mission.call?.state === 'RINGING' ? ' marker-call org-call' : ''}">${orgIcon(mission.org)}</div>`, '', 30)
    if (marker) {
      marker.options.title = mission.keyword
      marker.setIcon(pin).setTooltipContent(label(text))
      marker.phase = phase
      const layer = layerOf(mission)
      if (!marker.getLatLng().equals([mission.lat, mission.lon])) {
        // Die Gruppierung merkt sich den Ort, deshalb neu einordnen.
        layer.removeLayer(marker)
        layer.addLayer(marker.setLatLng([mission.lat, mission.lon]))
      } else {
        layer.refreshClusters(marker)
      }
    } else {
      marker = L.marker([mission.lat, mission.lon], { icon: pin, title: mission.keyword })
        .bindTooltip(label(text), { direction: 'top', offset: [0, -14] })
        .on('click', () => (game.dialog = { kind: 'mission', id: mission.id }))
      marker.phase = phase
      missionMarkers.set(mission.id, marker)
      layerOf(mission).addLayer(marker)
      if (started) marker.getElement()?.firstElementChild?.classList.add('marker-new')
    }
    marker.look = look
  }
  started = true
}

function syncFlights() {
  const flights = new Map([...game.shownMissions].filter(([, m]) => m.flight))
  removeMissing(flightMarkers, flights, flightLayer)
  for (const mission of flights.values()) {
    if (flightMarkers.has(mission.id)) continue
    const marker: VehicleMarker = L.marker([mission.lat, mission.lon], { icon: icon(`<div class="marker-flight">${FLIGHT_SVG}</div>`, 'marker-vehicle', 26), title: mission.keyword, zIndexOffset: 700 })
      .bindTooltip(label(mission.keyword), { direction: 'top', offset: [0, -14], permanent: true })
      .on('click', () => (game.dialog = { kind: 'mission', id: mission.id }))
    flightMarkers.set(mission.id, marker)
    flightLayer.addLayer(marker)
  }
}

function moveFlights(now: number, passed: number) {
  for (const [id, marker] of flightMarkers) {
    const flight = game.shownMissions.get(id)?.flight
    if (!flight) continue
    const pose = poseAt(flight.route, now - new Date(flight.departAt).getTime())
    marker.setLatLng([pose.lat, pose.lon])
    turnMarker(marker, pose.bearing, passed)
  }
}

/** Zeichen für einen Augenblick, zum Beispiel der Verdienst an der Einsatzstelle. */
const MOMENT_MS = 2400
function flash(at: L.LatLngExpression, html: string, name: string) {
  if (isStill()) return
  const marker = L.marker(at, { icon: L.divIcon({ html, className: `moment ${name}`, iconSize: [0, 0] }), interactive: false, keyboard: false, zIndexOffset: 3000 }).addTo(map)
  setTimeout(() => marker.remove(), MOMENT_MS)
}
watch(() => game.reward, (reward) => {
  if (reward) flash([reward.lat, reward.lon], `<b>+${formatNumber(reward.credits)}</b>`, 'moment-gain')
})
/** Status je Fahrzeug, um die Ankunft an der Einsatzstelle zu bemerken. */
let states = new Map<number, number>()
function noticeArrivals() {
  const now = new Map([...game.vehicles.values()].map((v) => [v.id, v.status]))
  for (const [id, status] of now) {
    const vehicle = game.vehicles.get(id)!
    if (status === 4 && states.get(id) === 3) flash([vehicle.lat, vehicle.lon], '<i></i>', 'moment-arrival')
  }
  states = now
}

function reportButton(id: number, name: string) {
  const button = document.createElement('button')
  button.className = 'btn btn-small'
  button.textContent = 'Gestaltung melden'
  button.addEventListener('click', () => {
    map.closePopup()
    game.dialog = { kind: 'graphicsReport', id, name }
  })
  return button
}

/** Auf der Karte ist nur, wer unterwegs ist oder mit einer Panne steht. Auf der Wache und am Einsatzort steht schon ein Symbol. Bei einer Verfolgung bleibt Status 4, das Fahrzeug fährt aber. */
const isMoving = (v: Vehicle) => ([1, 3, 4, 5, 7, 8].includes(v.status) || !!v.schoolTrip) && !!v.route || isStranded(v)

function syncVehicles() {
  fresh = true
  const outside = new Map([...game.vehicles, ...(onlyShared.value ? game.comradeVehicles : game.comrades)].filter(([, v]) => isMoving(v)))
  for (const [id, marker] of vehicleMarkers) {
    if (outside.has(id)) continue
    layers.vehicles.removeLayer(marker)
    layers.memberVehicles.removeLayer(marker)
    vehicleMarkers.delete(id)
  }
  if (followed.value !== undefined && !outside.has(followed.value)) followed.value = undefined
  for (const vehicle of outside.values()) {
    if (vehicleMarkers.has(vehicle.id)) continue
    const type = game.vehicleType.get(vehicle.typeId)
    const pack = game.looks.vehicle(vehicle.userId, vehicle.buildingId, type?.key)
    const org = type?.org ?? 'fire'
    const equipment = partsOf(vehicle, game.equipmentType, (key) => game.looks.equipment(vehicle.userId, vehicle.buildingId, key))
    const rig = rigOf({ look: pack, icon: type?.icon, org, air: !!type?.capabilities.air, ...equipment })
    const marker: VehicleMarker = L.marker([vehicle.lat, vehicle.lon], {
      icon: icon(rig.html, 'marker-vehicle', 26),
      title: vehicle.callsign,
      zIndexOffset: 500,
    })
      .bindTooltip(label(nameOf(vehicle)), { direction: 'top', offset: [0, -12] })
      .bindPopup(() => vehicleMenu(vehicle.id), { closeButton: false, className: 'vehicle-menu', offset: [0, -8] })
      // Ins Bild rücken nur beim Öffnen, sonst zöge das fahrende Fahrzeug die Karte mit.
      .on('popupopen', (e) => (e.popup.options.autoPan = false))
      .on('popupclose', (e) => (e.popup.options.autoPan = true))
      .on('click', () => {
        game.selectedVehicleId = vehicle.id
        // Sonst liegt der Rufname doppelt hinter dem Menü.
        marker.closeTooltip()
      })
    marker.rig = rig
    marker.air = !!type?.capabilities.air
    marker.org = org
    // Auf die Karte kommt es erst in `draw`, wenn es dort auch zu sehen ist.
    vehicleMarkers.set(vehicle.id, marker)
  }
  drawRoute()
}

const nameOf = (vehicle: Vehicle) => (game.vehicles.has(vehicle.id) ? vehicle.callsign : `${vehicle.callsign}, ${game.memberName(vehicle.userId)}`)
const vehicleLayer = (id: number) => (game.vehicles.has(id) ? 'vehicles' : 'memberVehicles')

/** Zeigt die Karte hier ein eigenes Bild, am Fahrzeug, am Anhänger oder am Behälter? */
function designed(vehicle: Vehicle): boolean {
  const parts = partsOf(vehicle, game.equipmentType, (key) => game.looks.equipment(vehicle.userId, vehicle.buildingId, key))
  return !!(game.looks.vehicle(vehicle.userId, vehicle.buildingId, game.vehicleType.get(vehicle.typeId)?.key) || parts.trailer?.look || parts.container?.look)
}

/** Auswahl nach dem Klick auf ein Fahrzeug. */
function vehicleMenu(id: number): HTMLElement {
  const vehicle = game.findVehicle(id)
  const menu = document.createElement('div')
  const title = document.createElement('strong')
  title.textContent = vehicle?.callsign ?? ''
  const option = (text: string, action: () => void) => {
    const button = document.createElement('button')
    button.className = 'btn btn-small'
    button.textContent = text
    button.addEventListener('click', () => {
      map.closePopup()
      action()
    })
    return button
  }
  menu.append(title, option('Verfolgen', () => startFollowing(id)))
  if (game.vehicles.has(id)) menu.append(option('Fahrzeug-Infos', () => (game.dialog = { kind: 'vehicle', id })))
  else if (vehicle && designed(vehicle)) menu.append(reportButton(vehicle.userId, game.memberName(vehicle.userId)))
  if (vehicle && !game.vehicles.has(id)) title.after(label(`${game.vehicleType.get(vehicle.typeId)?.name ?? ''} von ${game.memberName(vehicle.userId)}`))
  return menu
}

function startFollowing(id: number) {
  const marker = vehicleMarkers.get(id)
  if (!marker) return
  followed.value = id
  game.selectedVehicleId = id
  map.setView(marker.getLatLng(), Math.max(RIDE_ZOOM, map.getZoom()), { animate: false })
}

/** Beim Mitfahren zoomt das Mausrad auf das Fahrzeug statt auf den Mauszeiger. */
watch(followed, (id) => {
  map.options.scrollWheelZoom = map.options.touchZoom = id === undefined ? true : 'center'
})

watch(() => game.largeVehicles, scaleVehicles)

/** Beim Zoomen in Stufen: Mit jeder Änderung rechnet der Browser alle Zeichen der Karte neu. */
const stepped = (scale: number) => (Math.round(scale * 20) / 20).toFixed(2)
function setScale(name: string, scale: number) {
  const style = container.value?.style
  const value = stepped(scale)
  if (style && style.getPropertyValue(name) !== value) style.setProperty(name, value)
}
function scaleVehicles() {
  roadLimit = visibleDeviation(map.getZoom())
  vehicleScale = Number(stepped(vehicleScaleAt(map.getZoom(), game.largeVehicles)))
  setScale('--vehicle-scale', vehicleScale)
  // Von weit weg stehen Staus aus ganz Deutschland dicht beieinander.
  setScale('--sign-scale', Math.min(1, Math.max(0.45, 0.45 + (map.getZoom() - 6) * 0.14)))
}

function drawRoute() {
  routeLine?.remove()
  routeLine = undefined
  meeting?.remove()
  meeting = undefined
  const vehicle = game.selectedVehicleId ? game.findVehicle(game.selectedVehicleId) : undefined
  const route = vehicle && roads.of(vehicle, roadLimit, true)
  if (route) {
    routeLine = L.polyline(route.points.map(([lon, lat]): L.LatLngTuple => [lat, lon]), {
      color: '#e3121b', weight: 5, opacity: 0.75, interactive: false,
    }).addTo(map)
    if (vehicle.status === 7 && vehicle.doctorDue && vehicle.departAt) {
      const at = poseAt(route, Date.parse(vehicle.doctorDue) - Date.parse(vehicle.departAt))
      meeting = L.marker([at.lat, at.lon], { icon: L.divIcon({ className: 'meeting', html: 'Treffpunkt Notarzt', iconSize: [0, 0] }), interactive: false, keyboard: false, zIndexOffset: 2000 }).addTo(map)
    }
  }
}

/** Sichtbarer Ausschnitt mit etwas Rand. Fahrzeuge außerhalb werden nicht gezeichnet, das spart auf Tablets viel Rechenzeit. */
let view: L.LatLngBounds
let dots: ReturnType<typeof dotLayer> | undefined
/** Gerade sind mehr Fahrzeuge im Bild, als dieses Gerät einzeln zeichnen kann. */
let crowded = false
let moved = true
const SWEEP_MS = 120
let lastSweep = -SWEEP_MS
let lastPlaced = -SWEEP_MS
let following = false
/** Wer nicht zu sehen ist, wird nur so oft nachgerechnet. */
const REST_MS = 600
let lastError = ''

/** Punkte sieht man nur von weiter weg, dort rückt ein Fahrzeug zwischen zwei Bildern kaum einen Bildpunkt weiter. */
const DOTS_MS = 60

/** Das nächste Bild ist schon bestellt, bevor etwas schiefgehen kann. Sonst stünden nach einem Fehler alle Fahrzeuge für immer. */
function animate(time: number) {
  frame = requestAnimationFrame(animate)
  // Neue Fahrzeuge bekommen Platz und Blaulicht sofort, nicht erst mit dem nächsten gedrosselten Bild.
  if (!isDue(time - lastFrame, crowded ? Math.max(DOTS_MS, frameGap.value) : frameGap.value, fresh)) return
  fresh = false
  try {
    draw(time)
  } catch (e) {
    report(e)
    lastFrame = time
  }
}

/** Jeden Fehler nur einmal, sonst stünde er mit jedem Bild in der Konsole. */
function report(e: unknown) {
  if (String(e) !== lastError) console.error('Karte:', e)
  lastError = String(e)
}

interface Seen { id: number; marker: VehicleMarker; vehicle: Vehicle; drive?: Drive; elapsed: number; loadingMs: number }
/** Ein fehlerhaftes Fahrzeug darf die anderen nicht anhalten. */
function tryPlace(marker: VehicleMarker, vehicle: Vehicle, now: number) {
  try {
    return placeMarker(marker, vehicle, now)
  } catch (e) {
    report(e)
    return undefined
  }
}
function tryPose(...values: Parameters<typeof poseVehicle>) {
  try {
    poseVehicle(...values)
  } catch (e) {
    report(e)
  }
}
/** Nur was zu sehen ist, liegt auf der Karte. Alles andere kostete in jedem Bild Zeit, ohne dass es jemand sieht. */
function attach(marker: VehicleMarker, id: number, on: boolean) {
  const layer = layers[vehicleLayer(id)]
  if (on !== layer.hasLayer(marker)) {
    if (on) layer.addLayer(marker)
    else layer.removeLayer(marker)
  }
  if (!on) marker.shown = false
}

/** Manche Geräte liefern nach dem Aufwachen keine Bilder mehr, bis man neu darum bittet. */
const STALLED_MS = 2000
const watchdog = setInterval(() => {
  if (document.hidden || !map || performance.now() - lastFrame < STALLED_MS) return
  cancelAnimationFrame(frame)
  animate(performance.now())
}, STALLED_MS)

/** Bewegt fahrende Fahrzeuge in jedem Bild entlang ihrer Route. */
function draw(time: number) {
  view = (scene?.bounds() ?? map.getBounds()).pad(0.15)
  if (!deep.value && near && time - lastPlaced > SWEEP_MS && !near.contains(map.getBounds())) {
    lastPlaced = time
    placeStations()
  }
  const slow = time - lastSlow > 200
  let horn: { kind: Horn; volume: number; sample?: Sample } | undefined
  if (visible.vehicles || visible.memberVehicles) {
    const now = game.serverNow()
    const seen: Seen[] = []
    // Beim Verschieben wandert alles mit der Karte. Ob dabei jemand neu ins Bild kommt, reicht ein paar Mal je Sekunde.
    const sweep = moved && time - lastSweep > SWEEP_MS
    if (sweep) {
      moved = false
      lastSweep = time
    }
    for (const [id, marker] of vehicleMarkers) {
      const vehicle = game.findVehicle(id)
      if (!vehicle || !visible[vehicleLayer(id)]) continue
      if (!marker.shown && !sweep && id !== followed.value && time < (marker.rest ?? 0)) continue
      const place = tryPlace(marker, vehicle, now)
      if (place) seen.push(place)
      else {
        attach(marker, id, false)
        marker.rest = time + REST_MS
      }
    }
    crowded = !scene && isCrowded(seen.length, crowd.value, crowded)
    const spots: Dot[] = []
    for (const { id, marker, vehicle, drive, elapsed, loadingMs } of seen) {
      const asDot = crowded && id !== followed.value
      attach(marker, id, !asDot)
      marker.shown = true
      // Hubschrauber fliegen ohne Blaulicht.
      const emergency = isEmergency(vehicle) && !marker.air
      if (asDot) {
        const { lat, lng } = marker.getLatLng()
        spots.push({ id, lat, lon: lng, color: ORGS[marker.org ?? 'fire'].color, blue: emergency && elapsed >= 0, own: game.vehicles.has(id) })
      } else tryPose(marker, vehicle, drive, elapsed, loadingMs, time - lastFrame)
      const driving = elapsed >= 0 ? drive : undefined
      if (id === followed.value) {
        keepCentered(marker)
        if (slow && driving) {
          Object.assign(follow, { callsign: vehicle.callsign, kmh: Math.round(driving.kmh), emergency })
          follow.arrival = Math.max(0, (new Date(vehicle.arriveAt ?? now).getTime() - now) / 1000)
        }
      }
      if (slow && driving && game.sound && emergency && map.getZoom() >= HORN_ZOOM) {
        const type = game.vehicleType.get(vehicle.typeId)
        const kind = hornOf(type, vehicle.airHorn, driving.crossing)
        const volume = hornVolume(map.getZoom(), offsetFromCenter(marker))
        if (kind && volume > (horn?.volume ?? 0)) horn = { kind, volume, sample: hornSample(type, kind) }
      }
    }
    moveResponders(now, time - lastFrame, spots)
    moveAmbulances(now, time - lastFrame, spots)
    if (crowded) dots?.draw(spots, !isLean.value, isStill() || Math.floor(time / 350) % 2 === 0)
    else dots?.clear()
  } else dots?.clear()
  moveFlights(game.serverNow(), time - lastFrame)
  // Nur das nächste Fahrzeug ist zu hören, ein ganzer Zug wäre nur Lärm.
  if (slow) {
    // Nah an der ausgewählten Strecke soll auch ihre Linie auf der Straße liegen.
    const chosen = game.selectedVehicleId === undefined ? undefined : game.findVehicle(game.selectedVehicleId)
    if (chosen) roads.of(chosen, roadLimit, true)
    sound(horn?.kind, horn?.volume, horn?.sample)
    container.value?.classList.toggle('night', isNight(game.serverNow()))
    lastSlow = time
  }
  scene?.place()
  lastFrame = time
}

function keepCentered(marker: L.Marker) {
  if (scene) return scene.follow(marker.getLatLng())
  const offset = map.latLngToContainerPoint(marker.getLatLng()).subtract(map.getSize().divideBy(2)).round()
  if (!offset.x && !offset.y) return
  // Das eigene Nachrücken darf nicht sofort das nächste Bild anfordern, sonst liefe die Karte beim Verfolgen ungebremst.
  following = true
  nudge(map, offset)
  following = false
}

/** 0 = Kartenmitte, 1 = Rand. */
function offsetFromCenter(marker: L.Marker): number {
  const half = map.getSize().divideBy(2)
  const { x, y } = map.latLngToContainerPoint(marker.getLatLng()).subtract(half)
  return Math.max(Math.abs(x) / half.x, Math.abs(y) / half.y)
}

/* 3D-Karte */
const ground = useTemplateRef<HTMLDivElement>('ground')
const deep = computed(() => game.deepMap && game.has('map3d'))
const compass = ref(0)
const opening = ref(false)
let scene: Scene | undefined
let sceneRun = 0

async function showScene() {
  const run = ++sceneRun
  opening.value = true
  try {
    // Erst jetzt lädt der Browser die 3D-Technik. Wer sie nicht nutzt, merkt nichts davon.
    const { openScene } = await import('@/lib/scene')
    await nextTick()
    const opened = await openScene(map, ground.value!, {
      dark: game.darkMap, terrain: game.hills, lean: quality.value !== 'high', tiles,
      lies: (marker) => { const car = marker as VehicleMarker; return LYING.test(marker.options.icon?.options.className ?? '') && !car.rig?.upright },
      stale: () => run !== sceneRun,
      lost: () => giveUp(run),
      turned: (bearing) => (compass.value = bearing),
    })
    if (!opened) return
    if (run !== sceneRun) return opened.close()
    scene = opened
    compass.value = 0
  } catch (e) {
    report(e)
    giveUp(run)
  } finally {
    if (run === sceneRun) opening.value = false
  }
}
const LYING = /marker-(vehicle|responder)/

function giveUp(run: number) {
  if (run !== sceneRun) return
  game.deepMap = false
  game.toast('Dieses Gerät kann die 3D-Karte gerade nicht zeigen. Weiter geht es mit der normalen Karte.', 'error')
}

function closeScene() {
  sceneRun++
  opening.value = false
  scene?.close()
  scene = undefined
}
watch(deep, (on) => (on ? void showScene() : closeScene()), { flush: 'sync' })
// Die Feinheit des Bildes steht beim Aufbau fest.
watch(() => quality.value === 'high', () => {
  if (!deep.value) return
  closeScene()
  void showScene()
})
watch(() => game.darkMap, (on) => scene?.dark(on), { flush: 'post' })
watch(() => game.hills, (on) => scene?.terrain(on))

/** Ehrenamtliche Einsatzkräfte auf dem Weg zur Wache. */
function syncResponders() {
  responders.clear()
  responderLayer.clearLayers()
  for (const building of game.buildings.values()) {
    if (!musterOf(building, game.serverNow())) continue
    for (const responder of building.muster!.responders) {
      const [lon, lat] = responder.route.points[0]!
      const marker: VehicleMarker = L.marker([lat, lon], { icon: icon(carIcon(responders.size + building.id), 'marker-responder', 16), zIndexOffset: 400, keyboard: false })
        .bindTooltip(() => label(`Einsatzkraft auf dem Weg zu ${building.name}, noch ${formatDuration((new Date(responder.arriveAt).getTime() - game.serverNow()) / 1000)}`),
          { direction: 'top', offset: [0, -6] })
      responders.set(marker, responder)
    }
  }
}

/** Privatwagen der Ehrenamtlichen und Krankenwagen: im Gedränge ein Punkt wie alle anderen. */
function showHelper(layer: L.LayerGroup, marker: VehicleMarker, bearing: number, passed: number, spots: Dot[], org: Org) {
  const { lat, lng } = marker.getLatLng()
  const inView = view.contains(marker.getLatLng())
  if (inView && crowded) spots.push({ lat, lon: lng, color: ORGS[org].color, blue: false, own: false })
  const seen = inView && !crowded
  if (seen !== layer.hasLayer(marker)) {
    if (seen) layer.addLayer(marker)
    else layer.removeLayer(marker)
  }
  if (seen) turnMarker(marker, bearing, passed)
}

function moveResponders(now: number, passed: number, spots: Dot[]) {
  for (const [marker, responder] of responders) {
    if (now >= new Date(responder.arriveAt).getTime()) {
      responderLayer.removeLayer(marker)
      responders.delete(marker)
      continue
    }
    const pose = poseAt(responder.route, now - new Date(responder.departAt).getTime())
    marker.setLatLng([pose.lat, pose.lon])
    showHelper(responderLayer, marker, pose.bearing, passed, spots, 'fire')
  }
}

/** Krankenwagen der Kliniken bei einer Verlegung und auf dem Rückweg. */
function syncAmbulances() {
  ambulances.clear()
  ambulanceLayer.clearLayers()
  for (const trip of clinics.trips) {
    const [lon, lat] = trip.route.points[0]!
    const marker: VehicleMarker = L.marker([lat, lon], { icon: icon(TRANSFER_CAR, 'marker-responder marker-transfer', 22), zIndexOffset: 420, keyboard: false })
      .bindTooltip(() => label(trip.back ? `Krankenwagen zurück zu ${trip.fromName}`
        : `Verlegung zu ${trip.toName}, noch ${formatDuration((new Date(trip.arriveAt).getTime() - game.serverNow()) / 1000)}`), { direction: 'top', offset: [0, -8] })
    ambulances.set(marker, trip)
    ambulanceLayer.addLayer(marker)
  }
}

function moveAmbulances(now: number, passed: number, spots: Dot[]) {
  for (const [marker, trip] of ambulances) {
    if (now >= new Date(trip.arriveAt).getTime()) {
      ambulanceLayer.removeLayer(marker)
      ambulances.delete(marker)
      continue
    }
    const pose = poseAt(trip.route, now - new Date(trip.departAt).getTime())
    marker.setLatLng([pose.lat, pose.lon])
    showHelper(ambulanceLayer, marker, pose.bearing, passed, spots, 'ems')
  }
}

/** Auf der eigenen Wache steht schon ein Symbol. Vom Einsatzort oder aus einem Bereitstellungsraum wartet es sichtbar auf seine Abfahrt. */
function startsAtHome(vehicle: Vehicle, start: { lat: number; lon: number }) {
  const home = game.buildings.get(vehicle.buildingId) ?? game.memberBuildings.get(vehicle.buildingId)
  return !home || Math.abs(home.lat - start.lat) < 0.002 && Math.abs(home.lon - start.lon) < 0.002
}

/** Rückt das Fahrzeug an seine Stelle. Leer, wenn es dort gerade nicht zu sehen ist. */
function placeMarker(marker: VehicleMarker, vehicle: Vehicle, now: number): Seen | undefined {
  const seen = { id: vehicle.id, marker, vehicle, loadingMs: 0 }
  if (!vehicle.route || !vehicle.departAt) {
    const position = marker.getLatLng()
    if (position.lat !== vehicle.lat || position.lng !== vehicle.lon) marker.setLatLng([vehicle.lat, vehicle.lon])
    return view.contains(marker.getLatLng()) ? { ...seen, elapsed: -1 } : undefined
  }
  const elapsed = now - new Date(vehicle.departAt).getTime()
  // Vor Ablauf der Ausrückzeit ist das Fahrzeug nicht ausgerückt. Ein Abrollbehälter wird vorher sichtbar aufgezogen.
  const loadingMs = marker.rig?.loads ? game.world.limits.containerSeconds * 1000 : 0
  // Gefragt wird nur nach Strecken, die gleich zu sehen sind.
  const close = vehicle.id === followed.value || within(view, marker.getLatLng(), roads.off(vehicle))
  const drive = driveAt(roads.of(vehicle, close ? roadLimit : Infinity)!, elapsed)
  marker.setLatLng([drive.lat, drive.lon])
  // Beim Verfolgen rückt die Karte erst danach nach.
  const visible = (elapsed >= -loadingMs || !startsAtHome(vehicle, drive)) && (view.contains(marker.getLatLng()) || vehicle.id === followed.value)
  return visible ? { ...seen, drive, elapsed, loadingMs } : undefined
}

function poseVehicle(marker: VehicleMarker, vehicle: Vehicle, drive: Drive | undefined, elapsed: number, loadingMs: number, passed: number) {
  if (!drive) return
  const element = marker.getElement()
  element?.classList.toggle('emergency', elapsed >= 0 && isEmergency(vehicle))
  element?.classList.toggle('braking', drive.braking)
  if (marker.air) element?.classList.toggle('flying', elapsed >= 0)
  turnMarker(marker, drive.bearing, passed)
  if (marker.rig && element) poseMarker(marker, marker.rig, element, elapsed < 0 && loadingMs ? loadingAt(1 + elapsed / loadingMs) : LOADED)
}

function poseMarker(marker: VehicleMarker, rig: Rig, element: HTMLElement, loading: Loading) {
  const heading = marker.heading ?? 0
  if (rig.hitch !== undefined) {
    const zoom = map.getZoom()
    marker.tow = pull(marker.tow, map.project(marker.getLatLng(), zoom), heading, zoom, rig.hitch, vehicleScale, rig.axle)
  }
  // Bilder von der Seite stehen auch auf der gedrehten 3D-Karte aufrecht. Die anderen dreht die Szene.
  const turned = scene && rig.upright ? scene.bearing() : 0
  poseRig(element, rig, turned ? { heading: relative(heading, turned), loading, tow: marker.tow && { ...marker.tow, heading: relative(marker.tow.heading, turned) } } : { heading, loading, tow: marker.tow })
}

/** Kurven fährt das Symbol weich, auf dem kürzeren Weg. */
function turnMarker(marker: VehicleMarker, bearing: number, passed: number) {
  const turn = ((bearing - (marker.heading ?? bearing) + 540) % 360) - 180
  marker.heading = (marker.heading ?? bearing) + turn * (1 - Math.exp(-passed / 120))
  if (marker.rig) return
  const body = marker.getElement()?.firstElementChild as HTMLElement | undefined
  if (body) body.style.transform = `rotate(${marker.heading}deg)`
}

/** Wachen mit Fahrzeugen im Status 2. Ändert sich das, stimmt die Karte nicht mehr. */
const ready = computed(() => [...game.vehicles.values()].filter((v) => v.status === 2 && (!v.stagingId || game.stagingAreas.get(v.stagingId)?.coversId))
  .map((v) => `${v.stagingId ? `r${v.stagingId}` : v.buildingId}:${v.typeId}:${game.buildings.get(v.buildingId)?.volunteer}`).sort().join())

async function loadCoverage() {
  const current = ++coverageRequest
  coverage.loading = true
  const result = await api.coverage(coverage.minutes, coverage.org).catch(() => undefined)
  if (current !== coverageRequest) return
  coverage.loading = false
  coverage.failed = !result
  coverage.empty = !!result && !result.cells.length
  drawCoverage(result ?? { zoom: 0, cells: [] })
}

function drawCoverage(data: Coverage) {
  coverageLayer.clearLayers()
  for (const tile of tilesOf(data)) {
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = TILE
    const context = canvas.getContext('2d')!
    for (const [x, y, seconds] of tile.cells) {
      context.fillStyle = COVERAGE_COLORS[bandOf(seconds, coverage.minutes)]!
      context.fillRect(x, y, 1, 1)
    }
    L.imageOverlay(canvas.toDataURL(), [cornerOf(tile.x, tile.y, data.zoom), cornerOf(tile.x + TILE, tile.y + TILE, data.zoom)],
      { opacity: 0.6, className: 'coverage-tile' }).addTo(coverageLayer)
  }
}

/** Ausgewähltes gleich zeigen, Fahrzeugbewegungen gesammelt nachziehen. */
watch(() => [coverage.shown, coverage.minutes, coverage.org] as const, ([shown]) => {
  clearTimeout(coverageTimer)
  if (shown) {
    coverageLayer.addTo(map)
    void loadCoverage()
  } else {
    coverageRequest++
    coverageLayer.remove()
  }
})
watch(ready, () => {
  if (!coverage.shown) return
  clearTimeout(coverageTimer)
  coverageTimer = setTimeout(loadCoverage, 1500)
})

/** Ohne Mauszeiger folgt der Umkreis dem Antippen. */
const touch = window.matchMedia('(hover: none)').matches
/** Am Handy angetippte Stelle, die noch bestätigt werden muss. */
const spot = ref<{ lat: number; lon: number }>()
const radiusOf = (type?: BuildingType, building?: Building) => missionRadius(type, building, game.limits)
/** Einsatzradius des Gebäudes, das gerade platziert wird. 0 bei Gebäuden ohne eigene Einsätze. */
const placeRadius = computed(() => (game.placing?.kind === 'building' || game.placing?.kind === 'takeover' ? radiusOf(game.placing.type) : game.placing?.kind === 'move' ? radiusOf(game.placing.type, game.placing.building) : game.placing?.kind === 'event' ? game.placing.radius : 0))
const reachLayer = L.layerGroup()
let reach: L.Circle | undefined

function showReach(at: L.LatLng) {
  if (!placeRadius.value) return
  if (reach) reach.setLatLng(at)
  else reach = L.circle(at, { radius: placeRadius.value, color: '#fff', weight: 2, fillColor: '#e03131', fillOpacity: 0.2, interactive: false }).addTo(reachLayer)
}

/** Beim Bauen zeigt die Karte den Umkreis der neuen Wache und den der vorhandenen Wachen derselben Organisation. */
watch([() => game.placing, placeRadius], () => {
  reachLayer.clearLayers()
  reach = undefined
  spot.value = undefined
  const placing = game.placing
  if (!placing || placing.kind === 'major' || placing.kind === 'staging' || placing.kind === 'patrol' || !placeRadius.value) return void reachLayer.remove()
  if (placing.kind === 'event') return void reachLayer.addTo(map)
  for (const building of game.buildings.values()) {
    const type = game.buildingType.get(building.typeId)
    if (type?.org !== placing.type.org || !radiusOf(type, building) || placing.kind === 'move' && placing.building.id === building.id) continue
    L.circle([building.lat, building.lon], { radius: radiusOf(type, building), color: '#fff', weight: 1, dashArray: '5 6', fillColor: '#fff', fillOpacity: 0.07, interactive: false }).addTo(reachLayer)
  }
  reachLayer.addTo(map)
})

/** Gebiet des laufenden Verbandsevents. */
const eventLayer = L.layerGroup()
watch(() => game.alliance?.event, (event) => {
  eventLayer.clearLayers()
  if (!event) return
  L.circle([event.lat, event.lon], { radius: event.radius, color: '#e3121b', weight: 2, dashArray: '10 6', fillColor: '#e3121b', fillOpacity: 0.05, interactive: false }).addTo(eventLayer)
}, { immediate: true })

watch([() => sites.data, () => game.buildingTypes], () => map && syncSites())

/** In der Übungsstadt baut man nur auf den vorgegebenen Plätzen. */
/* Staus und Sperrungen */
let signs: L.Marker[] = []
/** Die Schilder aus ganz Deutschland rückten sonst bei jeder Bewegung der Karte mit. */
function placeSigns() {
  const near = map.getBounds().pad(0.5)
  for (const sign of signs) {
    if (deep.value || near.contains(sign.getLatLng())) layers.traffic.addLayer(sign)
    else layers.traffic.removeLayer(sign)
  }
}
const showTraffic = () => {
  layers.traffic.clearLayers()
  signs = []
  for (const o of game.traffic) {
    const jam = o.kind === 'JAM'
    const position: [number, number] = [o.lat, o.lon]
    if (jam) layers.traffic.addLayer(L.circle(position, { radius: o.radius, stroke: false, fillColor: '#E8A317', fillOpacity: 0.22, interactive: false }))
    const sign = jam
      ? '<svg viewBox="0 0 24 24" width="24" height="24"><path d="M12 2 23 21H1z" fill="#fff" stroke="#E3121B" stroke-width="2.4" stroke-linejoin="round"/><path d="M7.5 17.5h3M11 13.5h3M13.5 17.5h3" stroke="#1b1b1d" stroke-width="2.6"/></svg>'
      : '<svg viewBox="0 0 24 24" width="24" height="24"><circle cx="12" cy="12" r="9.5" fill="#fff" stroke="#E3121B" stroke-width="4.5"/></svg>'
    signs.push(L.marker(position, { icon: L.divIcon({ className: 'traffic-sign', html: sign, iconSize: [24, 24] }), alt: jam ? 'Stau' : 'Sperrung' })
      .bindTooltip(() => {
        const text = document.createElement('span')
        const minutes = Math.max(1, Math.ceil((new Date(o.endsAt).getTime() - game.now) / 60_000))
        const length = jam ? `, ${o.motorway ? `${formatNumber(Math.round(o.radius / 50) / 10)} km` : `${Math.round(o.radius / 50) * 100} m`} lang` : ''
        text.textContent = `${jam ? 'Stau' : 'Gesperrt'}: ${o.street}${length}, noch etwa ${minutes} min`
        return text
      }))
  }
  placeSigns()
}
watch(() => game.traffic, showTraffic)
watch(deep, () => {
  if (!map) return
  placeSigns()
  placeStations()
}, { flush: 'sync' })
watch(() => clinics.trips, syncAmbulances)

/* Strecke für Streifenfahrten: gesetzte Punkte und der Weg dazwischen */
const patrolLayer = L.layerGroup()
const patrolInfo = ref<{ meters: number; seconds: number }>()
const patrolSaving = ref(false)
let patrolRun = 0
let patrolTimer: ReturnType<typeof setTimeout> | undefined
const drawn = computed(() => (game.placing?.kind === 'patrol' ? game.placing.points : undefined))
function drawPatrol(points: { lat: number; lon: number }[] | undefined) {
  const id = ++patrolRun
  clearTimeout(patrolTimer)
  patrolLayer.clearLayers()
  patrolInfo.value = undefined
  if (!points) return void patrolLayer.remove()
  patrolLayer.addTo(map)
  points.forEach((p, i) => L.marker([p.lat, p.lon], { icon: L.divIcon({ className: 'patrol-point', html: String(i + 1), iconSize: [26, 26] }), title: 'Punkt entfernen' })
    .on('click', () => points.splice(i, 1)).addTo(patrolLayer))
  if (points.length < 2) return
  patrolTimer = setTimeout(async () => {
    const found = await game.attempt(() => api.previewPatrol(points))
    if (!found || id !== patrolRun) return
    patrolInfo.value = found
    L.polyline(found.points.map(([lon, lat]) => [lat, lon] as [number, number]), { color: '#E3121B', weight: 5, opacity: 0.85, interactive: false }).addTo(patrolLayer)
  }, 500)
}
watch(drawn, drawPatrol, { deep: true })
// Mit dem zweiten Fenster wird die Karte mitten im Zeichnen neu aufgebaut.
onMounted(() => drawn.value && drawPatrol(drawn.value))
onBeforeUnmount(() => clearTimeout(patrolTimer))
async function savePatrol() {
  const plan = game.placing
  if (plan?.kind !== 'patrol' || !plan.name.trim()) return
  patrolSaving.value = true
  const ok = await game.attempt(() => api.savePatrol(plan.id, plan.name.trim(), plan.points).then(() => true))
  patrolSaving.value = false
  if (!ok) return
  game.placing = null
  game.dialog = { kind: 'plan', tab: 'patrol' }
}

/** Ein Punkt auf der Karte für das, was gerade gesetzt wird. */
function choose(at: L.LatLng) {
  if (game.placing?.kind === 'patrol') {
    if (game.placing.points.length < 15) game.placing.points.push({ lat: at.lat, lon: at.lng })
    return
  }
  showReach(at)
  // Am Handy gibt es keinen Mauszeiger: Erst den Umkreis zeigen, dann bestätigen.
  if (touch && placeRadius.value) spot.value = { lat: at.lat, lon: at.lng }
  else emit('place', { lat: at.lat, lon: at.lng })
}

const practicing = computed(() => !!game.me?.practice && game.placing?.kind === 'building')
const siteLayer = L.layerGroup()
watch(practicing, (now) => {
  siteLayer.clearLayers()
  if (!now) return void siteLayer.remove()
  const taken = [...game.buildings.values()].map((b) => L.latLng(b.lat, b.lon))
  const free = game.world.practiceSites.filter((s) => !taken.some((t) => t.distanceTo([s.lat, s.lon]) < 60))
  for (const site of free) {
    const label = document.createElement('span')
    label.textContent = site.name
    // data-guide="practice-site"
    label.dataset.guide = 'practice-site'
    const marker = L.marker([site.lat, site.lon], { icon: L.divIcon({ className: 'site', html: label, iconSize: [0, 0] }), title: `Bauplatz ${site.name}`, zIndexOffset: 3000 })
    marker.on('click', () => emit('place', { lat: site.lat, lon: site.lon }))
    marker.on('mouseover', () => showReach(marker.getLatLng()))
    marker.addTo(siteLayer)
  }
  siteLayer.addTo(map)
  if (free.length) map.fitBounds(L.latLngBounds(free.map((s) => [s.lat, s.lon])), { padding: [70, 50], maxZoom: 13 })
}, { flush: 'post' })
// Nach der Übung wieder ganz Deutschland zeigen.
watch(() => game.me?.practice, (now, before) => { if (before && !now) map.fitBounds(GERMANY) })

/** Das iPhone kennt kein Vollbild für Teile der Seite. */
const canFullscreen = document.fullscreenEnabled
function toggleFullscreen() {
  if (document.fullscreenElement) void document.exitFullscreen()
  else void wrapper.value?.requestFullscreen()
}

watch(() => [...game.buildings.values()], () => {
  syncBuildings()
  syncResponders()
})
/** Fahrzeuge bekommen ihr Zeichen nur beim Ausrücken. Nach einer neuen Gestaltung entstehen alle neu. */
watch(() => game.looks, () => {
  syncBuildings()
  syncMemberBuildings()
  syncContainers()
  for (const marker of vehicleMarkers.values()) for (const layer of [layers.vehicles, layers.memberVehicles]) layer.removeLayer(marker)
  vehicleMarkers.clear()
  syncVehicles()
})
watch(() => [[...game.memberBuildings.values()], game.alliance?.members], syncMemberBuildings)
watch(() => game.world.globalSchools, syncSchools)
watch(() => [[...game.stagingAreas.values()], [...game.vehicles.values()].filter((v) => v.stagingId).map((v) => `${v.stagingId}:${v.status}`).join()], syncStaging)
watch(() => game.containers, syncContainers)
watch(() => [...game.shownMissions.values()], syncMissions)
watch(() => [...game.vehicles.values(), ...game.comrades.values(), ...(onlyShared.value ? game.comradeVehicles.keys() : [])], () => {
  syncVehicles()
  syncPosts()
  noticeArrivals()
})
// Wer an einer globalen Lage nicht beteiligt ist, erfährt von der Abfahrt fremder Fahrzeuge nur über den Einsatz.
watch(() => [...game.comradeVehicles.values()].filter((v) => v.postAt), syncPosts)
watch(() => game.selectedVehicleId, drawRoute)
/** Gefundene Adresse */
let pin: L.Marker | undefined
watch(() => game.focus, (f) => {
  if (!f) return
  followed.value = undefined
  map.setView([f.lat, f.lon], Math.max(f.zoom, map.getZoom()))
  pin?.remove()
  pin = undefined
  if (!f.pin) return
  const label = document.createElement('span')
  label.textContent = f.pin
  pin = L.marker([f.lat, f.lon], { icon: L.divIcon({ className: 'found', html: '<span></span>', iconSize: [28, 38], iconAnchor: [14, 38] }), interactive: false, zIndexOffset: 2000 })
    .bindTooltip(label, { permanent: true, direction: 'top', offset: [0, -38] }).addTo(map)
  if (game.placing) {
    showReach(L.latLng(f.lat, f.lon))
    spot.value = { lat: f.lat, lon: f.lon }
  }
})
watch(() => game.mapZoom, (zoom) => {
  if (!zoom) return
  // Während eine Stufe noch läuft, übergeht Leaflet die nächste.
  const inner = map as L.Map & { _animatingZoom?: boolean; _onZoomTransitionEnd(): void }
  if (inner._animatingZoom) inner._onZoomTransitionEnd()
  map.setZoom(map.getZoom() + zoom.step)
})
function showLayers() {
  for (const key of LAYER_KEYS) {
    if (visible[key]) layers[key].addTo(map)
    else layers[key].remove()
  }
}
watch([memberMode, () => game.world.features.allianceMap], () => {
  localStorage.setItem('memberVehicles', memberMode.value)
  visible.memberVehicles = memberMode.value !== 'off'
  syncVehicles()
})
watch(visible, () => {
  if (followed.value !== undefined && !visible[vehicleLayer(followed.value)]) followed.value = undefined
  localStorage.setItem('hiddenLayers', LAYER_KEYS.filter((key) => !visible[key]).join())
  showLayers()
})
</script>

<template>
  <section ref="wrapper" class="map" :class="{ placing: game.placing, dark: game.darkMap, deep: deep && !opening }" aria-label="Karte">
    <div v-if="deep" ref="ground" class="ground" />
    <div ref="container" class="canvas" />
    <button v-if="canFullscreen" class="btn control fullscreen" title="Vollbild" aria-label="Vollbild" @click="toggleFullscreen"><UiIcon name="fullscreen" /></button>
    <button v-if="deep" class="btn control compass" title="Nach Norden ausrichten" aria-label="Nach Norden ausrichten" @click="scene?.north()"><svg viewBox="0 0 20 20" width="20" height="20" :style="{ rotate: `${-compass}deg` }" aria-hidden="true"><path d="M10 1.5 14 10H6z" fill="var(--brand-red)" /><path d="M10 18.5 6 10h8z" fill="#d9d9dc" /></svg></button>
    <p v-if="opening" class="hint" role="status">3D-Karte wird geladen …</p>
    <div class="control layers">
      <button v-if="!docked" class="btn" data-guide="layers" :aria-expanded="game.layerMenu" @click="game.layerMenu = !game.layerMenu">Ebenen</button>
      <Teleport to="body" :disabled="fullscreen"><Transition name="menu"><div v-if="game.layerMenu" ref="layerBox" class="menu" :class="docked ? 'docked' : 'floating'" :style="layerPlace" role="group" tabindex="-1" aria-label="Ebenen der Karte" @keydown.esc.stop="closeLayers">
        <header><strong>Ebenen</strong><button type="button" class="close" aria-label="Ebenen schließen" @click="closeLayers"><UiIcon name="close" :size="16" /></button></header>
        <label><input v-model="visible.buildings" type="checkbox" /> Wachen</label>
        <label v-if="sites.available"><input v-model="visible.sites" type="checkbox" /> Vorgeplante Wachen</label>
        <label><input v-model="visible.hospitals" type="checkbox" /> Krankenhäuser</label>
        <label><input v-model="visible.schools" type="checkbox" /> Schulen</label>
        <label><input v-model="visible.missions" type="checkbox" /> Einsätze</label>
        <label><input v-model="visible.alliance" type="checkbox" /> Verbundseinsätze</label>
        <label><input v-model="visible.vehicles" type="checkbox" /> Fahrzeuge</label>
        <label v-if="game.has('traffic')"><input v-model="visible.traffic" type="checkbox" /> Staus und Sperrungen</label>
        <label v-if="game.alliance && game.has('allianceMap')"><input v-model="visible.memberBuildings" type="checkbox" /> Gebäude der Mitglieder</label>
        <label v-if="game.alliance" class="members">Fahrzeuge der Mitglieder
          <select :value="onlyShared && memberMode === 'always' ? 'shared' : memberMode" class="input" @change="memberMode = ($event.target as HTMLSelectElement).value as MemberMode">
            <option v-if="game.has('allianceMap')" value="always">Immer anzeigen</option>
            <option value="shared">Nur in freigegebenen Einsätzen</option>
            <option value="off">Nicht anzeigen</option>
          </select>
        </label>
        <fieldset class="borders">
          <legend>Grenzen</legend>
          <label v-for="kind in BORDER_KINDS" :key="kind.key"><input v-model="borders[kind.key]" type="checkbox" /> {{ kind.name }}</label>
          <p v-if="bordersFailed" class="muted">Die Grenzen ließen sich nicht laden.</p>
          <p v-else-if="bordersMissing.some((kind) => borders[kind])" class="muted">Einen Teil davon liest der Server gerade noch ein.</p>
        </fieldset>
        <fieldset class="borders">
          <legend>Echte Wachen und Schulen</legend>
          <div class="all">
            <button type="button" class="btn btn-small" :disabled="REAL_STATIONS.every((k) => k.key === 'school' || realStations[k.key])" @click="showRealStations(true)">Alle Wachen</button>
            <button type="button" class="btn btn-small" :disabled="!REAL_STATIONS.some((k) => realStations[k.key])" @click="showRealStations(false)">Keine</button>
          </div>
          <div v-for="group in REAL_GROUPS" :key="group.name" role="group" :aria-label="group.name">
            <strong>{{ group.name }}</strong>
            <label v-for="kind in group.kinds" :key="kind.key"><input v-model="realStations[kind.key]" type="checkbox" /> <i class="dot" :style="{ background: `var(${kind.color})` }" />{{ kind.name }}</label>
          </div>
          <p v-if="realStationsFailed" class="muted">Die echten Orte ließen sich nicht laden.</p>
          <p v-else-if="realStationsMissing.some((kind) => realStations[kind])" class="muted">Einen Teil davon liest der Server gerade noch ein, oder es ist keiner eingetragen.</p>
        </fieldset>
        <label><input v-model="game.darkMap" type="checkbox" /> Dunkle Karte</label>
        <label v-if="game.has('map3d')"><input v-model="game.deepMap" type="checkbox" /> 3D-Karte</label>
        <label v-if="deep" class="sub"><input v-model="game.hills" type="checkbox" /> Berge und Täler</label>
        <label><input v-model="coverage.shown" type="checkbox" /> Abdeckung</label>
      </div></Transition></Teleport>
    </div>
    <CoverageControl v-if="coverage.shown" v-model:minutes="coverage.minutes" v-model:org="coverage.org" :loading="coverage.loading" :empty="coverage.empty" :failed="coverage.failed" />
    <Transition name="hint"><div v-if="followed !== undefined && !game.placing" class="hint follow">
      <strong>{{ follow.callsign }}</strong>
      <span>{{ follow.kmh }} km/h</span>
      <span v-if="follow.emergency">Blaulicht</span>
      <span>Ankunft in {{ formatDuration(follow.arrival) }}</span>
      <button class="btn btn-small" @click="followed = undefined">Nicht mehr verfolgen</button>
    </div></Transition>
    <!-- In der Einführung steht dasselbe schon in der Leiste darüber. -->
    <form v-if="game.placing?.kind === 'patrol'" class="hint" @submit.prevent="savePatrol">
      <p>Klicke nacheinander auf die Punkte deiner Strecke. Ein Klick auf einen Punkt entfernt ihn.</p>
      <p v-if="patrolInfo"><strong>{{ formatKm(patrolInfo.meters) }}</strong> je Runde, etwa {{ formatDuration(patrolInfo.seconds) }}</p>
      <input v-model="game.placing.name" class="input" maxlength="60" placeholder="Name der Strecke" aria-label="Name der Strecke" />
      <button class="btn btn-small btn-primary" :disabled="patrolSaving || !patrolInfo || !game.placing.name.trim()">Speichern</button>
      <button type="button" class="btn btn-small" @click="game.placing = null">Abbrechen</button>
    </form>
    <Transition name="hint"><div v-if="game.placing && game.placing.kind !== 'patrol' && (spot || !guide.running)" class="hint" role="status">
      <template v-if="spot"><template v-if="game.placing.kind === 'event'">In diesem Kreis entstehen die Einsätze des Events. </template><template v-else-if="placeRadius">Der Kreis zeigt, wo die meisten Einsätze dieser Wache liegen. </template>Tippe woanders hin, um die Stelle zu verschieben.
        <button class="btn btn-small btn-primary" data-guide="place-here" @click="emit('place', spot)">{{ game.placing.kind === 'move' ? 'Hierher verschieben' : game.placing.kind === 'event' ? 'Diese Region nehmen' : game.placing.kind === 'staging' ? 'Hier einrichten' : game.placing.kind === 'building' && game.placing.plan ? 'Hier vormerken' : 'Hier bauen' }}</button></template>
      <template v-else-if="practicing">Tippe auf einen der gelben Bauplätze.</template>
      <template v-else>Tippe oder klicke auf die Karte, um „{{ game.placing.name }}“ {{ game.placing.kind === 'move' ? 'dorthin zu verschieben' : game.placing.kind === 'staging' ? 'einzurichten' : game.placing.kind === 'building' && game.placing.plan ? 'dort vorzumerken' : 'zu platzieren' }}, oder suche oben eine Adresse.<template v-if="game.placing.kind === 'takeover' && game.placing.address"> In deiner Liste steht: {{ game.placing.address }}.</template><template v-if="placeRadius"> Der Kreis zeigt {{ game.placing.kind === 'event' ? 'die Region mit einem Umkreis' : 'den Einsatzradius' }} von {{ formatKm(placeRadius) }}.</template></template>
      <button class="btn btn-small" @click="game.placing = null">Abbrechen</button>
    </div></Transition>
  </section>
</template>

<style scoped>
.map { position: relative; height: 100%; min-height: 0; isolation: isolate; }
.canvas { height: 100%; }
/* Nur die Kacheln werden umgekehrt. Wachen, Fahrzeuge und Einsätze behalten ihre Farben. */
.dark .canvas { background: #1d1d1f; }
/* An jeder Kachel statt an der ganzen Ebene: So rechnet die Grafikkarte jede nur einmal um und nicht alle in jedem Bild. */
.dark .canvas :deep(.leaflet-tile-pane .leaflet-tile) { filter: invert(1) hue-rotate(180deg) brightness(0.85) contrast(0.88) saturate(0.55); }
.canvas.on-dot { cursor: pointer; }
.placing .canvas, .placing .ground :deep(canvas) { cursor: crosshair; }
/* 3D-Karte: Der Boden liegt darunter, von der flachen Karte bleiben Zeichen, Hinweise und Knöpfe. */
.ground { position: absolute; inset: 0; background: #dcd9d3; }
.dark .ground { background: #1d1d1f; }
.deep .canvas { position: relative; background: none; pointer-events: none; }
.deep .canvas :deep(.leaflet-overlay-pane), .deep .canvas :deep(.leaflet-real-stations-pane) { display: none; }
.deep .canvas :deep(.leaflet-borders-pane canvas), .deep .canvas :deep(.leaflet-control-scale) { display: none; }
.deep .canvas :deep(.leaflet-marker-icon.leaflet-interactive), .deep .canvas :deep(.leaflet-popup), .deep .canvas :deep(.leaflet-control) { pointer-events: auto; }
.canvas.deep :deep(.marker-vehicle[style*='rotateX']) { filter: drop-shadow(var(--depth-x) var(--depth-y) 0 #2c2c30) drop-shadow(var(--depth-x) var(--depth-y) 0 #2c2c30); }
.compass { left: 10px; top: 120px; display: grid; place-items: center; width: 32px; height: 32px; padding: 0; }
.sub { margin-left: 20px; }
.borders { margin: 4px 0; padding: 4px 0; border: 0; border-block: 1px solid var(--line); }
.borders legend { float: left; width: 100%; padding: 0; font: 700 14px/1.6 var(--font-head); }
.borders label { display: block; }
.borders strong { display: block; margin-top: 6px; font: 600 13px/1.4 var(--font-head); color: var(--text-muted); }
.borders .all { display: flex; clear: both; gap: 6px; padding: 2px 0; }
.borders .dot { display: inline-block; width: 9px; height: 9px; margin-right: 5px; border-radius: 50%; }
.borders p { max-width: 240px; margin: 2px 0; font-size: 13px; }
.canvas :deep(.border-label span) { position: absolute; translate: -50% -50%; color: #3c3c40; font: 600 13px/1.1 var(--font-head); text-align: center; white-space: nowrap; text-shadow: 0 0 3px #fff, 0 0 3px #fff, 0 0 5px #fff; }
.canvas :deep(.border-label.state span) { font-size: 18px; letter-spacing: 0.04em; text-transform: uppercase; opacity: 0.8; }
.canvas :deep(.border-label.city span) { color: #a30f18; }
.canvas :deep(.border-label.seat span) { color: #8a4000; }
.canvas :deep(.border-label.town span) { font-weight: 500; font-size: 12px; }
.dark .canvas :deep(.border-label span) { color: #ececee; text-shadow: 0 0 3px #000, 0 0 3px #000, 0 0 5px #000; }
.dark .canvas :deep(.border-label.city span) { color: #ff9a9e; }
.dark .canvas :deep(.border-label.seat span) { color: #ffc58f; }
.canvas :deep(.site) { width: auto !important; height: auto !important; }
.canvas :deep(.site span) { position: absolute; left: 0; bottom: 0; translate: -50% 0; padding: 9px 12px; background: var(--guide); border: 2px solid #111; border-radius: var(--radius); color: #111; font: 700 16px/1 var(--font-head); white-space: nowrap; box-shadow: 0 2px 6px #0008; }
.canvas :deep(.site span::after) { content: ''; position: absolute; left: 50%; top: 100%; width: 4px; height: 12px; translate: -50% 0; background: #111; }
.canvas :deep(.site:hover span), .canvas :deep(.site:focus-visible span) { background: #fff; }
.canvas :deep(.found span) { position: absolute; left: 3px; top: 3px; width: 22px; height: 22px; background: var(--brand-red); border: 3px solid #fff; border-radius: 50% 50% 50% 0; rotate: -45deg; box-shadow: 0 1px 5px #0009; }
.canvas :deep(.patrol-point) { display: grid; place-items: center; background: var(--brand-red); border: 2px solid #fff; border-radius: 50%; color: #fff; font: 700 14px/1 var(--font-head); box-shadow: 0 1px 4px #0009; }
form.hint { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; }
form.hint p { flex-basis: 100%; margin: 0; }
.control { position: absolute; z-index: 1000; }
.fullscreen { left: 10px; top: 80px; width: 32px; height: 32px; padding: 0; font-size: 16px; }
.layers { right: 10px; top: 10px; text-align: right; }
.menu { width: max-content; margin: 4px 0 0 auto; padding: 8px 12px; display: grid; gap: 6px; text-align: left; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
.menu header { display: flex; align-items: center; justify-content: space-between; gap: 12px; font: 600 15px var(--font-head); }
.close { display: grid; place-items: center; width: 28px; height: 28px; margin-right: -6px; padding: 0; background: none; border: 0; border-radius: var(--radius); color: var(--text-muted); }
.close:hover { background: var(--surface-2); color: #fff; }
/* Über Karte, Bereichsleiste und wartenden Anrufen: Am Handy ist sonst nicht genug Platz, um das Menü zu bedienen und zu schließen. */
.menu.floating { position: fixed; outline: none; z-index: 2010; right: max(8px, env(safe-area-inset-right)); top: max(8px, env(safe-area-inset-top)); margin: 0; max-height: calc(100vh - 16px); max-height: calc(100dvh - 16px - env(safe-area-inset-top) - env(safe-area-inset-bottom)); overflow-y: auto; overscroll-behavior: contain; box-shadow: var(--shadow); }
.menu.floating header { position: sticky; z-index: 1; top: -8px; margin: -8px -12px 0; padding: 4px 12px; background: var(--surface-3); }
@media (pointer: coarse) { .close { width: 44px; height: 44px; } }
.menu.docked { position: fixed; outline: none; z-index: 1300; margin: 0; max-height: calc(100vh - 16px); overflow-y: auto; border-radius: var(--radius-large); box-shadow: var(--shadow); }
.members { display: grid; gap: 4px; }
.menu-enter-active, .menu-leave-active { transition: opacity var(--quick), translate var(--quick) var(--ease); }
.menu-enter-from, .menu-leave-to { opacity: 0; translate: 0 -6px; }
.hint-enter-active, .hint-leave-active { transition: opacity var(--calm), translate var(--calm) var(--ease); }
.hint-enter-from, .hint-leave-to { opacity: 0; translate: 0 -10px; }
.hint { position: absolute; z-index: 1000; left: 50%; top: 10px; transform: translateX(-50%); width: max-content; max-width: 70%; padding: 8px 12px; background: var(--brand-black); border: 1px solid var(--brand-red); border-radius: var(--radius); color: #fff; }
.hint .btn { margin: 2px 6px 2px 0; }
.follow { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 14px; font-variant-numeric: tabular-nums; }
.canvas :deep(.vehicle-menu .leaflet-popup-content-wrapper), .canvas :deep(.vehicle-menu .leaflet-popup-tip) { background: var(--surface-3); color: #fff; border: 1px solid var(--border); }
.canvas :deep(.vehicle-menu .leaflet-popup-content) { margin: 10px 12px; }
.canvas :deep(.vehicle-menu .leaflet-popup-content > div) { display: grid; gap: 6px; min-width: 150px; }
@media (max-width: 600px) { .hint { top: auto; bottom: 90px; width: calc(100% - 20px); max-width: none; } }
/* Am quer gehaltenen Handy bleibt von der Karte nur ein Streifen, „Abbrechen“ läge sonst außerhalb. */
@media (max-height: 500px) { .hint { position: fixed; z-index: 1250; top: auto; bottom: calc(66px + env(safe-area-inset-bottom)); } }
</style>
