<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { LOADED, loadingAt } from '@/lib/container'
import { isStill } from '@/lib/motion'
import { poseRig, rigOf } from '@/lib/rig'
import { pull, type Tow } from '@/lib/trailer'
import type { EquipmentLook, EquipmentType, VehicleLook, VehicleType } from '@/lib/types'

/** Probefahrt im Grafikpack: ein Fahrzeug zieht oder trägt den Entwurf und bewegt sich wie auf der Karte. */
const props = defineProps<{ type: EquipmentType; look?: EquipmentLook; carriers: { type: VehicleType; look?: VehicleLook }[] }>()
const SCALE = 2.2
/** Bildpunkte je Sekunde. */
const SPEED = 75
const LOADING_MS = 6000
/** Rundkurs mit weiten und engen Kurven. */
const TRACK = 'M120 40H520C600 40 610 130 530 130H430C360 130 370 200 440 200H520C600 200 600 270 520 270H120C40 270 40 200 110 190H200C260 180 250 110 190 110H120C50 110 50 40 120 40Z'

const track = useTemplateRef<SVGPathElement>('track')
const stage = useTemplateRef<HTMLElement>('stage')
const marker = useTemplateRef<HTMLElement>('marker')
const chosen = ref<string>()
const lit = ref(true)
const running = ref(!isStill())
const mode = ref<'drive' | 'load'>('drive')
watch(() => props.type.key, () => (mode.value = 'drive'))

const designed = (c: { look?: VehicleLook }) => !!c.look
const carrier = computed(() => props.carriers.find((c) => c.type.key === chosen.value) ?? props.carriers.find(designed) ?? props.carriers[0])
const rig = computed(() => {
  const own = { key: props.type.key, look: props.look }
  return carrier.value && rigOf({
    look: carrier.value.look, icon: carrier.value.type.icon, org: carrier.value.type.org, [props.type.kind === 'TRAILER' ? 'trailer' : 'container']: own,
  })
})
/** Warum der Entwurf an diesem Fahrzeug nicht zu sehen ist. */
const HINTS = {
  side: 'Dieses Fahrzeug steht auf der Karte von der Seite. Dafür fehlt noch dein Bild von der Seite.',
  top: 'Dieses Fahrzeug zeigt die Karte von oben. Dafür fehlt noch dein Bild von oben.',
  fit: 'Auf dem Zeichen dieses Fahrzeugs ist kein Behälter zu sehen. Gestalte auch das Fahrzeug, dann passt beides zusammen.',
}
const missing = computed(() => (rig.value?.missing ? HINTS[rig.value.missing] : ''))

let frame = 0
let last = 0
let way = 0
let clock = 0
let tow: Tow | undefined
let heading = 90
function draw(time: number) {
  frame = requestAnimationFrame(draw)
  const passed = Math.min(100, time - last)
  last = time
  const element = marker.value
  if (!element || !rig.value || !track.value || !stage.value) return
  if (running.value) {
    clock += passed
    if (mode.value === 'drive') way = (way + (passed * SPEED) / 1000) % track.value.getTotalLength()
  }
  const total = track.value.getTotalLength()
  const at = track.value.getPointAtLength(way)
  const ahead = track.value.getPointAtLength((way + 4) % total)
  const bearing = mode.value === 'load' ? 90 : (Math.atan2(ahead.x - at.x, at.y - ahead.y) * 180) / Math.PI
  heading += ((((bearing - heading) % 360) + 540) % 360 - 180) * (1 - Math.exp(-passed / 120))
  const place = mode.value === 'load' ? { x: 320, y: 155 } : at
  if (rig.value.hitch !== undefined) tow = pull(tow, place, heading, 0, rig.value.hitch, SCALE, rig.value.axle)
  element.style.left = `${place.x}px`
  element.style.top = `${place.y}px`
  // Nach dem Aufziehen bleibt er kurz so stehen.
  const progress = (clock % (LOADING_MS * 1.3)) / LOADING_MS
  poseRig(element, rig.value, { heading, tow, loading: mode.value === 'load' ? loadingAt(progress) : LOADED })
}
onMounted(() => (frame = requestAnimationFrame(draw)))
onBeforeUnmount(() => cancelAnimationFrame(frame))
watch([() => props.type.key, () => carrier.value?.type.key, mode], () => (tow = undefined))
function load() {
  mode.value = 'load'
  clock = 0
  running.value = true
}
</script>

<template>
  <div class="rig" role="group" aria-label="Probefahrt">
    <div class="tools">
      <label>{{ type.kind === 'TRAILER' ? 'Zugfahrzeug' : 'Trägerfahrzeug' }}
        <select class="input" :value="carrier?.type.key" @change="chosen = ($event.target as HTMLSelectElement).value">
          <option v-for="c in carriers" :key="c.type.key" :value="c.type.key">{{ c.type.shortName }}{{ c.look ? ' (aus deinem Pack)' : '' }}</option>
        </select>
      </label>
      <template v-if="type.kind === 'CONTAINER'">
        <button type="button" class="btn" :aria-pressed="mode === 'drive'" :class="{ 'btn-primary': mode === 'drive' }" @click="mode = 'drive'">Fahrt</button>
        <button type="button" class="btn" :aria-pressed="mode === 'load'" :class="{ 'btn-primary': mode === 'load' }" @click="load">Aufladen</button>
      </template>
      <button type="button" class="btn" @click="running = !running">{{ running ? 'Anhalten' : 'Weiter' }}</button>
      <label class="check"><input v-model="lit" type="checkbox" /> Blaulicht</label>
    </div>
    <div v-if="carrier" class="scroll">
      <div ref="stage" class="ground" :style="{ '--vehicle-scale': SCALE }">
        <svg viewBox="0 0 640 310" width="640" height="310" aria-hidden="true">
          <template v-if="mode === 'drive'"><path :d="TRACK" class="kerb" /><path :d="TRACK" class="tar" /><path :d="TRACK" class="line" /></template>
          <path v-else d="M0 155H640" class="yard" />
          <path ref="track" :d="TRACK" fill="none" />
        </svg>
        <!-- eslint-disable-next-line vue/no-v-html -- eigene Zeichnung aus geprüften Zahlen und Bildnummern -->
        <div v-if="rig" ref="marker" class="marker-vehicle" :class="{ emergency: lit }" v-html="rig.html" />
      </div>
    </div>
    <p v-else class="muted">Dafür gibt es gerade kein Fahrzeug.</p>
    <p v-if="missing" class="warn">{{ missing }}</p>
  </div>
</template>

<style scoped>
.rig { display: grid; gap: 8px; }
.tools { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; }
.tools label:not(.check) { display: grid; gap: 3px; }
.check { display: flex; align-items: center; gap: 6px; min-height: 34px; }
.scroll { overflow-x: auto; border-radius: var(--radius); }
.ground { position: relative; width: 640px; height: 310px; margin-inline: auto; background: #cfd8bd; overflow: hidden; }
.ground > svg { display: block; }
path { fill: none; }
.kerb { stroke: #f2f0ea; stroke-width: 40; }
.tar { stroke: #6a6e72; stroke-width: 35; }
.line { stroke: #e8e8e8; stroke-width: 1.5; stroke-dasharray: 12 14; }
.yard { stroke: #8b8f92; stroke-width: 130; }
.marker-vehicle { position: absolute; z-index: 0; width: 26px; height: 26px; margin: -13px 0 0 -13px; }
/* Beim Ziehen an den Reglern entsteht das Zeichen neu und soll nicht jedes Mal auftauchen. */
.marker-vehicle :deep(> div) { animation: none; }
.warn { margin: 0; color: var(--fms-3); }
</style>
