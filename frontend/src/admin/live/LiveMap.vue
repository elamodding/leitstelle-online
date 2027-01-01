<script setup lang="ts">
import L from 'leaflet'
import '@/lib/smoothZoom'
import 'leaflet.markercluster'
import { onBeforeUnmount, onMounted, useTemplateRef, watch } from 'vue'
import { buildingIcon, orgIcon } from '@/lib/icons'
import { exactRoutes, visibleDeviation, within } from '@/lib/exactRoutes'
import { poseAt } from '@/lib/route'
import { isMajor } from '@/lib/mission'
import { ORGS } from '@/lib/orgs'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { GlobalArea, LiveMission, LiveVehicle, Position } from '../types'
import type { Drawing, Shapes } from './shapes'

const props = defineProps<{
  missions: LiveMission[]
  vehicles: LiveVehicle[]
  vehicleId?: number
  drawing?: Drawing
  shapes: Shapes
  areas: GlobalArea[]
  focus?: Position & { key: number }
  serverNow: () => number
}>()
const emit = defineEmits<{ mission: [id: number]; vehicle: [id: number]; area: []; click: [position: Position] }>()

const FRAME_MS = 200

const admin = useAdmin()
const container = useTemplateRef<HTMLDivElement>('container')
let map: L.Map
let timer: ReturnType<typeof setInterval> | undefined
let observer: ResizeObserver | undefined
let route: L.Polyline | undefined
const roads = exactRoutes(adminApi.routes, drawRoute)
const renderer = L.canvas({ tolerance: 6 })
const missionLayer = L.markerClusterGroup({
  maxClusterRadius: 34,
  showCoverageOnHover: false,
  iconCreateFunction: (cluster) => icon(`<div class="marker-cluster-count">${cluster.getChildCount()}</div>`, 34),
})
const vehicleLayer = L.layerGroup()
const shapeLayer = L.layerGroup()
const areaLayer = L.layerGroup()
const missionMarkers = new Map<number, L.Marker & { look?: string }>()
const vehicleMarkers = new Map<number, L.CircleMarker>()
let byId = new Map<number, LiveVehicle>()

const icon = (html: string, size: number) => L.divIcon({ html, className: '', iconSize: [size, size] })

/** Namen stammen von Spielern, deshalb als Text und nie als HTML. */
function label(text: string): HTMLElement {
  const element = document.createElement('span')
  element.textContent = text
  return element
}

const pick = (e: L.LeafletMouseEvent) => emit('click', { lat: e.latlng.lat, lon: e.latlng.lng })

function phaseOf(mission: LiveMission) {
  if (mission.working || mission.done) return 'working'
  // Vor Ort, aber die Arbeit ruht: Dort fehlt noch etwas.
  if (mission.onSite && !mission.enroute) return 'short'
  return mission.enroute ? 'enroute' : 'open'
}

function syncMissions() {
  const current = new Set(props.missions.map((m) => m.id))
  const gone = [...missionMarkers].filter(([id]) => !current.has(id))
  missionLayer.removeLayers(gone.map(([, marker]) => marker))
  gone.forEach(([id]) => missionMarkers.delete(id))
  const added: L.Marker[] = []
  for (const mission of props.missions) {
    const look = `phase-${phaseOf(mission)}${isMajor(mission) ? ' marker-major' : ''}${mission.special ? ' marker-special' : ''}`
    const text = `${mission.keyword}, ${mission.address} (${mission.global ? 'alle Spieler' : mission.owner})`
    let marker = missionMarkers.get(mission.id)
    if (marker?.look === look + text) continue
    const pin = icon(`<div class="marker-pin marker-mission ${look}">${orgIcon(mission.org)}</div>`, 30)
    if (marker) {
      marker.setIcon(pin).setTooltipContent(label(text))
    } else {
      marker = L.marker([mission.lat, mission.lon], { icon: pin, title: mission.keyword })
        .bindTooltip(label(text), { direction: 'top', offset: [0, -14] })
        .on('click', () => emit('mission', mission.id))
      missionMarkers.set(mission.id, marker)
      added.push(marker)
    }
    marker.look = look + text
  }
  missionLayer.addLayers(added)
}

/** @param near im Bild, dort zählt die genaue Strecke */
function positionOf(vehicle: LiveVehicle, near = false): L.LatLngTuple {
  if (!vehicle.route || !vehicle.departAt) return [vehicle.lat, vehicle.lon]
  const pose = poseAt(roads.of(vehicle, near ? visibleDeviation(map.getZoom()) : Infinity)!, props.serverNow() - new Date(vehicle.departAt).getTime())
  return [pose.lat, pose.lon]
}

function syncVehicles() {
  byId = new Map(props.vehicles.map((v) => [v.id, v]))
  for (const [id, marker] of vehicleMarkers) {
    if (byId.has(id)) continue
    marker.remove()
    vehicleMarkers.delete(id)
  }
  for (const vehicle of props.vehicles) {
    const known = vehicleMarkers.get(vehicle.id)
    if (known) {
      // Neue Lage sofort übernehmen, stehende Fahrzeuge fasst die Animation nicht an.
      known.setLatLng(positionOf(vehicle))
      continue
    }
    const org = admin.vehicleType.get(vehicle.typeId)?.org ?? 'fire'
    vehicleMarkers.set(vehicle.id, L.circleMarker(positionOf(vehicle), {
      renderer, radius: 6, color: '#fff', weight: 1.5, fillColor: ORGS[org].color, fillOpacity: 1,
      bubblingMouseEvents: false,
    })
      .bindTooltip(label(`${vehicle.callsign} (${vehicle.owner})`), { direction: 'top', offset: [0, -6] })
      .on('click', (e) => (props.drawing ? pick(e) : emit('vehicle', vehicle.id)))
      .addTo(vehicleLayer))
  }
  drawRoute()
}

/** Bewegt nur Fahrzeuge auf Fahrt, fünfmal je Sekunde reicht für die Übersicht. */
function animate() {
  if (document.hidden) return
  const view = map.getBounds().pad(0.2)
  for (const [id, marker] of vehicleMarkers) {
    const vehicle = byId.get(id)
    if (!vehicle?.route) continue
    const position = positionOf(vehicle, within(view, marker.getLatLng(), roads.off(vehicle)))
    if (view.contains(position) || view.contains(marker.getLatLng())) marker.setLatLng(position)
  }
}

function drawRoute() {
  route?.remove()
  const vehicle = props.vehicleId === undefined ? undefined : byId.get(props.vehicleId)
  const points = vehicle && roads.of(vehicle, visibleDeviation(map.getZoom()), true)?.points
  route = points && L.polyline(points.map(([lon, lat]): L.LatLngTuple => [lat, lon]), {
    color: '#e3121b', weight: 5, opacity: 0.75, interactive: false,
  }).addTo(map)
}

function drawShapes() {
  shapeLayer.clearLayers()
  const { point, staging, area, region } = props.shapes
  if (staging) {
    L.marker([staging.lat, staging.lon], { icon: icon(`<div class="marker-pin marker-staging">${buildingIcon('staging', 'fire')}</div>`, 34), interactive: false }).addTo(shapeLayer)
  }
  if (point) {
    L.marker([point.lat, point.lon], { icon: icon('<div class="marker-pin marker-mission marker-special phase-open"></div>', 30), interactive: false }).addTo(shapeLayer)
  }
  for (const [points, color] of [[area, '#e3121b'], [region, '#f2c80f']] as const) {
    if (!points.length) continue
    const corners = points.map((p): L.LatLngTuple => [p.lat, p.lon])
    L.polygon(corners, { color, weight: 2, fillOpacity: 0.12, interactive: false }).addTo(shapeLayer)
    corners.forEach((c) => L.circleMarker(c, { radius: 4, color, fillColor: '#fff', fillOpacity: 1, weight: 2, interactive: false }).addTo(shapeLayer))
  }
}

function drawAreas() {
  areaLayer.clearLayers()
  for (const { area, vehicles } of props.areas) {
    const count = vehicles.filter((v) => v.status === 2).length
    L.marker([area.lat, area.lon], { icon: icon(`<div class="marker-pin marker-staging marker-global">${buildingIcon('staging', 'fire')}${count ? `<b>${count}</b>` : ''}</div>`, 34), title: area.name })
      .bindTooltip(label(`${area.name}, ${count} Fahrzeuge stehen bereit`), { direction: 'top', offset: [0, -16] })
      .on('click', (e) => (props.drawing ? pick(e) : emit('area'))).addTo(areaLayer)
  }
}

onMounted(() => {
  map = L.map(container.value!, { minZoom: 5, maxZoom: 18, preferCanvas: true }).fitBounds([[47.2, 5.8], [55.1, 15.1]])
  map.attributionControl.setPrefix('Leaflet')
  L.tileLayer('/tiles/{z}/{x}/{y}.png', {
    maxZoom: 18,
    attribution: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende',
  }).addTo(map)
  map.addLayer(vehicleLayer).addLayer(missionLayer).addLayer(areaLayer).addLayer(shapeLayer)
  map.on('click', pick)
  map.on('zoomend', drawRoute)
  observer = new ResizeObserver(() => map.invalidateSize())
  observer.observe(container.value!)
  syncMissions()
  syncVehicles()
  drawShapes()
  drawAreas()
  timer = setInterval(animate, FRAME_MS)
})
onBeforeUnmount(() => {
  clearInterval(timer)
  roads.close()
  observer?.disconnect()
  map.remove()
})

watch(() => props.missions, syncMissions)
watch(() => props.vehicles, syncVehicles)
watch(() => props.vehicleId, drawRoute)
watch(() => props.shapes, drawShapes, { deep: true })
watch(() => props.areas, drawAreas)
watch(() => props.focus, (f) => f && map.setView([f.lat, f.lon], Math.max(13, map.getZoom())))
</script>

<template>
  <!-- Leaflet setzt eigene Klassen auf seinen Behälter, wechselnde Klassen gehören deshalb an den Rahmen. -->
  <div class="map" :class="{ drawing }"><div ref="container" class="canvas" role="region" aria-label="Lagekarte" /></div>
</template>

<style scoped>
.map { height: 100%; isolation: isolate; }
.canvas { height: 100%; }
.drawing .canvas { cursor: crosshair; }
/* Beim Zeichnen gehen Klicks durch Symbole hindurch auf die Karte. */
.drawing :deep(.leaflet-marker-icon) { pointer-events: none; }
</style>
