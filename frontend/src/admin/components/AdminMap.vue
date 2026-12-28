<script setup lang="ts">
import L from 'leaflet'
import '@/lib/smoothZoom'
import { onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { api } from '@/lib/api'
import type { Place } from '@/lib/types'
import type { Position } from '../types'

/** Kleine Karte zum Auswählen eines Punktes. */
const props = defineProps<{ marks?: Position[]; start?: Position }>()
const point = defineModel<Position>()
const container = useTemplateRef<HTMLDivElement>('container')
const search = ref('')
const places = ref<Place[]>([])
let map: L.Map
let marker: L.Marker | undefined
let timer: ReturnType<typeof setTimeout> | undefined

onMounted(() => {
  map = L.map(container.value!, { minZoom: 5, maxZoom: 18 })
  map.attributionControl.setPrefix('Leaflet')
  L.tileLayer('/tiles/{z}/{x}/{y}.png', {
    maxZoom: 18,
    attribution: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende',
  }).addTo(map)
  map.on('click', (e) => (point.value = { lat: e.latlng.lat, lon: e.latlng.lng }))
  for (const m of props.marks ?? []) {
    L.circleMarker([m.lat, m.lon], { radius: 6, color: '#fff', weight: 2, fillColor: '#e3121b', fillOpacity: 1, interactive: false }).addTo(map)
  }
  const start = point.value ?? props.start
  if (start) map.setView([start.lat, start.lon], 14)
  else if (props.marks?.length) map.fitBounds(L.latLngBounds(props.marks.map((m) => [m.lat, m.lon])).pad(0.3), { maxZoom: 13 })
  else map.fitBounds([[47.2, 5.8], [55.1, 15.1]])
  draw()
})
onBeforeUnmount(() => map.remove())

function draw() {
  marker?.remove()
  marker = point.value && L.marker([point.value.lat, point.value.lon], {
    icon: L.divIcon({ html: '<div class="marker-pin marker-mission phase-open"></div>', className: '', iconSize: [30, 30] }),
  }).addTo(map)
}
watch(point, draw)

watch(search, (text) => {
  clearTimeout(timer)
  timer = setTimeout(async () => {
    const found = text.trim().length < 2 ? [] : await api.places(text).catch(() => [])
    if (text === search.value) places.value = found
  }, 200)
})

function show(place: Place) {
  places.value = []
  map.setView([place.lat, place.lon], 14)
}
</script>

<template>
  <div class="picker">
    <div class="search" @keydown.esc.stop="places = []">
      <input v-model="search" class="input" type="search" placeholder="Ort suchen" aria-label="Ort auf der Karte suchen" @keydown.enter.prevent="places[0] && show(places[0])" />
      <ul v-if="places.length">
        <li v-for="(place, i) in places" :key="i"><button type="button" @click="show(place)">{{ place.name }} <span class="muted">{{ place.postcode }}</span></button></li>
      </ul>
    </div>
    <div ref="container" class="canvas" />
    <small class="muted">{{ point ? `Gewählt: ${point.lat.toFixed(5)}, ${point.lon.toFixed(5)}` : 'Klicke auf die Karte, um die Stelle zu wählen.' }}</small>
  </div>
</template>

<style scoped>
.picker { display: grid; gap: 6px; isolation: isolate; }
.canvas { height: 300px; cursor: crosshair; }
.search { position: relative; }
ul { position: absolute; z-index: 1100; left: 0; right: 0; margin: 2px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
li button { width: 100%; padding: 6px 8px; background: none; border: 0; text-align: left; }
li button:hover, li button:focus { background: var(--hover); }
</style>
