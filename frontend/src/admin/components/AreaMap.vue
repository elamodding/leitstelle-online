<script setup lang="ts">
import L from 'leaflet'
import '@/lib/smoothZoom'
import { onBeforeUnmount, onMounted, useTemplateRef, watch } from 'vue'
import type { Position } from '../types'

/** Karte zum Zeichnen eines Gebiets: Jeder Klick setzt eine Ecke. */
const MAX_POINTS = 200
const area = defineModel<Position[]>({ required: true })
const container = useTemplateRef<HTMLDivElement>('container')
const layer = L.layerGroup()
let map: L.Map

function draw() {
  layer.clearLayers()
  const corners = area.value.map((p): L.LatLngTuple => [p.lat, p.lon])
  if (corners.length > 1) L.polygon(corners, { color: '#e3121b', weight: 2, fillOpacity: 0.15, interactive: false }).addTo(layer)
  corners.forEach((c) => L.circleMarker(c, { radius: 5, color: '#e3121b', fillColor: '#fff', fillOpacity: 1, weight: 2, interactive: false }).addTo(layer))
}

onMounted(() => {
  map = L.map(container.value!, { minZoom: 5, maxZoom: 16 })
  map.attributionControl.setPrefix('Leaflet')
  L.tileLayer('/tiles/{z}/{x}/{y}.png', {
    maxZoom: 18,
    attribution: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende',
  }).addTo(map)
  layer.addTo(map)
  if (area.value.length > 1) map.fitBounds(L.latLngBounds(area.value.map((p) => [p.lat, p.lon])).pad(0.2))
  else map.fitBounds([[47.2, 5.8], [55.1, 15.1]])
  map.on('click', (e) => {
    if (area.value.length < MAX_POINTS) area.value = [...area.value, { lat: e.latlng.lat, lon: e.latlng.lng }]
  })
  draw()
})
onBeforeUnmount(() => map.remove())
watch(area, draw)
</script>

<template>
  <div class="drawing">
    <div ref="container" class="canvas" role="region" aria-label="Gebiet zeichnen" />
    <div class="actions">
      <button type="button" class="btn btn-small" :disabled="!area.length" @click="area = area.slice(0, -1)">Letzte Ecke entfernen</button>
      <button type="button" class="btn btn-small" :disabled="!area.length" @click="area = []">Gebiet löschen</button>
      <small class="muted">{{ area.length < 3 ? 'Klicke mindestens drei Ecken auf die Karte.' : `${area.length} Ecken` }}</small>
    </div>
  </div>
</template>

<style scoped>
.drawing { display: grid; gap: 6px; isolation: isolate; }
.canvas { height: 340px; cursor: crosshair; }
</style>
