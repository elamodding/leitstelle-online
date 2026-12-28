<script setup lang="ts">
import L from 'leaflet'
import '@/lib/smoothZoom'
import { onBeforeUnmount, onMounted, useTemplateRef, watch } from 'vue'

/** Dichte der offenen Einsätze: Halbdurchsichtige Kreise überlagern sich und werden dort heller, wo viel los ist. */
const props = defineProps<{ points: [number, number][] }>()
const container = useTemplateRef<HTMLDivElement>('container')
let map: L.Map
const layer = L.layerGroup()
const renderer = L.canvas()

function draw() {
  layer.clearLayers()
  for (const [lat, lon] of props.points) {
    for (const [radius, fillOpacity] of [[18, 0.12], [10, 0.22], [4, 0.6]] as const) {
      L.circleMarker([lat, lon], { renderer, radius, stroke: false, fillColor: '#ff6b5e', fillOpacity, interactive: false }).addTo(layer)
    }
  }
}
onMounted(() => {
  map = L.map(container.value!, { minZoom: 5, maxZoom: 14 }).fitBounds([[47.2, 5.8], [55.1, 15.1]]).addLayer(layer)
  map.attributionControl.setPrefix('Leaflet')
  L.tileLayer('/tiles/{z}/{x}/{y}.png', {
    opacity: 0.45,
    attribution: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>-Mitwirkende',
  }).addTo(map)
  draw()
})
onBeforeUnmount(() => map.remove())
watch(() => props.points, draw)
</script>

<template>
  <div ref="container" class="heat" role="img" :aria-label="`Karte mit ${points.length} offenen Einsätzen`" />
</template>

<style scoped>
.heat { height: 420px; isolation: isolate; background: #111; }
</style>
