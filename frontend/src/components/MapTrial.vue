<script setup lang="ts">
import L from 'leaflet'
import { nudge } from '@/lib/smoothZoom'
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { LOADED, loadingAt } from '@/lib/container'
import { isNight } from '@/lib/graphics'
import { isStill } from '@/lib/motion'
import { MAX_ZOOM, poseRig, RIDE_ZOOM, rigOf, vehicleScaleAt } from '@/lib/rig'
import { groundTiles } from '@/lib/tiles'
import { driveAt } from '@/lib/route'
import { pull, type Tow } from '@/lib/trailer'
import type { EquipmentLook, EquipmentType, Route, VehicleLook, VehicleType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Der Entwurf fährt auf der echten Karte über echte Straßen. Nur der Spieler selbst sieht das, im Spiel ändert sich nichts. */
const props = defineProps<{ title: string; vehicles: { type: VehicleType; look?: VehicleLook }[]; gears: { type: EquipmentType; look?: EquipmentLook }[]; bare?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const BERLIN = { lat: 52.5163, lon: 13.3777 }
const LOADING_MS = 5000
/** So lange steht das Fahrzeug nach jeder Runde. */
const REST_MS = 1500
const TEMPOS = [1, 2, 4]

const game = useGame()
const home = game.ownStations[0] ?? BERLIN
const canvas = useTemplateRef<HTMLElement>('canvas')
const vehicleKey = ref(props.vehicles[0]?.type.key)
/** `bare`: Ein Fahrzeug fährt zuerst allein. */
const gearKey = ref(props.bare ? '' : props.gears[0]?.type.key ?? '')
const vehicle = computed(() => props.vehicles.find((v) => v.type.key === vehicleKey.value) ?? props.vehicles[0])
const gear = computed(() => props.gears.find((g) => g.type.key === gearKey.value))
const blue = ref(true)
const night = ref(game.darkMap || isNight(game.serverNow()))
const ride = ref(true)
const original = ref(false)
const running = ref(!isStill())
const tempo = ref(1)
const kmh = ref(0)
const route = shallowRef<Route>()
const loading = ref(false)
const problem = ref('')

const rig = computed(() => {
  const own = gear.value && { key: gear.value.type.key, look: original.value ? undefined : gear.value.look }
  return vehicle.value && rigOf({
    look: original.value ? undefined : vehicle.value.look, icon: vehicle.value.type.icon, org: vehicle.value.type.org,
    air: !!vehicle.value.type.capabilities.air,
    ...(own && { [gear.value!.type.kind === 'TRAILER' ? 'trailer' : 'container']: own }),
  })
})

let map: L.Map
let marker: L.Marker | undefined
let line: L.Polyline | undefined
let observer: ResizeObserver | undefined
let frame = 0
let last = 0
let elapsed = 0
let heading: number | undefined
let tow: Tow | undefined
let request = 0
const start = () => (rig.value?.loads ? -LOADING_MS : 0)

/** Holt eine Strecke, die hier beginnt und wieder hierher führt. */
async function drive(lat: number, lon: number) {
  if (!vehicle.value) return
  const mine = ++request
  loading.value = true
  problem.value = ''
  try {
    const found = await api.testDrive(lat, lon, vehicle.value.type.key)
    if (mine !== request) return
    route.value = found
    elapsed = start()
    heading = tow = undefined
    line?.remove()
    line = L.polyline(found.points.map(([x, y]): L.LatLngTuple => [y, x]), { color: '#e3121b', weight: 4, opacity: 0.55, interactive: false }).addTo(map)
    redraw()
    if (ride.value) map.setView([found.points[0]![1], found.points[0]![0]], Math.max(16, map.getZoom()), { animate: false })
    else map.fitBounds(line.getBounds(), { padding: [30, 30], animate: false })
  } catch (error) {
    if (mine === request) problem.value = error instanceof Error ? error.message : 'Die Strecke ließ sich nicht laden.'
  } finally {
    if (mine === request) loading.value = false
  }
}
const here = () => {
  const { lat, lng } = map.getCenter()
  void drive(lat, lng)
}
function redraw() {
  const first = route.value?.points[0]
  if (!rig.value || !first) return
  const icon = L.divIcon({ html: rig.value.html, className: 'marker-vehicle', iconSize: [26, 26] })
  if (marker) marker.setIcon(icon)
  else marker = L.marker([first[1], first[0]], { icon, interactive: false, keyboard: false }).addTo(map)
  const element = marker.getElement()
  if (element) delete element.dataset.loaded
}
watch(rig, (now, before) => {
  if (!now?.loads !== !before?.loads) elapsed = start()
  tow = undefined
  redraw()
}, { flush: 'post' })
// Andere Fahrzeuge fahren anders schnell, Hubschrauber sogar geradeaus.
watch(vehicleKey, () => {
  const first = route.value?.points[0]
  void drive(first?.[1] ?? home.lat, first?.[0] ?? home.lon)
})

function draw(time: number) {
  frame = requestAnimationFrame(draw)
  const passed = Math.min(100, time - last)
  last = time
  const element = marker?.getElement()
  if (!marker || !element || !rig.value || !route.value) return
  const end = route.value.times[route.value.times.length - 1]!
  if (running.value) elapsed += passed * (elapsed < 0 ? 1 : tempo.value)
  if (elapsed > end + REST_MS) elapsed = start()
  const at = driveAt(route.value, elapsed)
  marker.setLatLng([at.lat, at.lon])
  const turn = ((at.bearing - (heading ?? at.bearing) + 540) % 360) - 180
  heading = (heading ?? at.bearing) + turn * (1 - Math.exp((-passed * tempo.value) / 120))
  element.classList.toggle('emergency', blue.value && !!route.value.emergency && elapsed >= 0)
  element.classList.toggle('braking', at.braking || elapsed >= end)
  element.classList.toggle('flying', !!vehicle.value?.type.capabilities.air && elapsed >= 0 && elapsed < end)
  const zoom = map.getZoom()
  if (rig.value.hitch !== undefined) tow = pull(tow, map.project(marker.getLatLng(), zoom), heading, zoom, rig.value.hitch, vehicleScaleAt(zoom, game.largeVehicles), rig.value.axle)
  poseRig(element, rig.value, { heading, tow, loading: elapsed < 0 && rig.value.loads ? loadingAt(1 + elapsed / LOADING_MS) : LOADED })
  if (ride.value && !loading.value) {
    const offset = map.latLngToContainerPoint(marker.getLatLng()).subtract(map.getSize().divideBy(2)).round()
    if (offset.x || offset.y) nudge(map, offset)
  }
  const speed = running.value ? Math.round(at.kmh) : 0
  if (Math.abs(speed - kmh.value) > 1 || !speed) kmh.value = speed
}

const scale = () => canvas.value?.style.setProperty('--vehicle-scale', String(vehicleScaleAt(map.getZoom(), game.largeVehicles)))
/** Beim Mitfahren zoomt das Mausrad auf das Fahrzeug statt auf den Mauszeiger. */
watch(ride, (on) => (map.options.scrollWheelZoom = map.options.touchZoom = on ? 'center' : true))
onMounted(() => {
  map = L.map(canvas.value!, { minZoom: 6, maxZoom: MAX_ZOOM, scrollWheelZoom: 'center', touchZoom: 'center' }).setView([home.lat, home.lon], RIDE_ZOOM)
  groundTiles().addTo(map)
  map.attributionControl.setPrefix('Leaflet')
  map.on('zoom zoomend', scale).on('dragstart', () => (ride.value = false))
  scale()
  observer = new ResizeObserver(() => map.invalidateSize())
  observer.observe(canvas.value!)
  frame = requestAnimationFrame(draw)
  void drive(home.lat, home.lon)
})
onBeforeUnmount(() => {
  request++
  cancelAnimationFrame(frame)
  observer?.disconnect()
  map.remove()
})
</script>

<template>
  <BaseDialog :title="title" full @close="emit('close')">
    <div class="trial">
      <div class="tools">
        <label v-if="vehicles.length > 1">Fahrzeug
          <select v-model="vehicleKey" class="input"><option v-for="v in vehicles" :key="v.type.key" :value="v.type.key">{{ v.type.shortName }}{{ v.look ? ' (aus deinem Pack)' : '' }}</option></select></label>
        <label v-if="bare && gears.length">Mit Anhänger oder Behälter
          <select v-model="gearKey" class="input"><option value="">ohne</option><option v-for="g in gears" :key="g.type.key" :value="g.type.key">{{ g.type.shortName }}{{ g.look ? ' (aus deinem Pack)' : '' }}</option></select></label>
        <button type="button" class="btn" @click="running = !running">{{ running ? 'Anhalten' : 'Fahren' }}</button>
        <button v-for="t in TEMPOS" :key="t" type="button" class="btn" :class="{ 'btn-primary': tempo === t }" :aria-pressed="tempo === t" :aria-label="`${t}-faches Tempo`" @click="tempo = t">{{ t }}×</button>
        <button type="button" class="btn" :disabled="loading" title="Neue Strecke ab der Mitte der Karte" @click="here">Hier fahren</button>
        <label class="check"><input v-model="ride" type="checkbox" /> Mitfahren</label>
        <label v-if="route?.emergency !== false" class="check"><input v-model="blue" type="checkbox" /> Blaulicht</label>
        <label class="check"><input v-model="night" type="checkbox" /> Nacht</label>
        <label class="check"><input v-model="original" type="checkbox" /> Zum Vergleich: ohne dein Pack</label>
      </div>
      <div class="stage" :class="{ dark: night, night }">
        <div ref="canvas" class="canvas" />
        <span v-if="route" class="speed">{{ kmh }} km/h</span>
        <p v-if="problem || loading" class="note" role="status">{{ problem || 'Strecke wird gesucht …' }}</p>
      </div>
      <slot />
      <p class="muted">Nur du siehst diese Fahrt. Verschiebe die Karte und tippe auf „Hier fahren“, um eine andere Gegend auszuprobieren.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.trial { display: flex; flex-direction: column; gap: 10px; height: 100%; min-height: 0; padding: 12px 14px; }
.tools { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; }
.tools label:not(.check) { display: grid; gap: 3px; }
.check { display: flex; align-items: center; gap: 6px; min-height: 34px; }
.stage { position: relative; flex: 1 0 min(46vh, 420px); isolation: isolate; border-radius: var(--radius); overflow: hidden; }
.canvas { position: absolute; inset: 0; }
.dark .canvas { background: #1d1d1f; }
.dark .canvas :deep(.leaflet-tile-pane) { filter: invert(1) hue-rotate(180deg) brightness(0.85) contrast(0.88) saturate(0.55); }
.stage :deep(.marker-vehicle > div) { animation: none; }
.speed, .note { position: absolute; z-index: 500; margin: 0; padding: 4px 10px; border-radius: var(--radius); background: rgb(20 20 21 / 85%); color: #fff; }
.speed { right: 10px; top: 10px; font: 700 18px/1.3 var(--font-head); font-variant-numeric: tabular-nums; }
.note { left: 50%; bottom: 24px; translate: -50% 0; }
.trial > p { margin: 0; }
</style>
