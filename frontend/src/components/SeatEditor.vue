<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import { MAX_SHIFT } from '@/lib/graphics'
import { poseRig, rigOf } from '@/lib/rig'
import { pull } from '@/lib/trailer'
import type { EquipmentLook, EquipmentType, VehicleLook, VehicleType } from '@/lib/types'
import SeatControls from './SeatControls.vue'

/** Großes stehendes Gespann: Der Behälter oder Anhänger lässt sich mit dem Finger, der Maus, den Pfeiltasten und Reglern an seinen Platz bringen. */
const props = defineProps<{ type: EquipmentType; look: EquipmentLook; view: 'side' | 'top'; carriers: { type: VehicleType; look?: VehicleLook }[] }>()
const emit = defineEmits<{ change: [part: Partial<EquipmentLook>] }>()

const stage = useTemplateRef<HTMLElement>('stage')
const marker = useTemplateRef<HTMLElement>('marker')
const trailer = computed(() => props.type.kind === 'TRAILER')
/** Ein aufrechtes Bild sitzt nur auf einem aufrechten Fahrzeug, eins von oben nur auf einem von oben. */
const fits = (look?: VehicleLook) => (props.view === 'side' ? !!look?.side && !look.top : !look || !!look.top)
const usable = computed(() => props.carriers.filter((c) => fits(c.look)))
const chosen = ref<string>()
const carrier = computed(() => usable.value.find((c) => c.type.key === chosen.value) ?? usable.value[0])
const SCALE = computed(() => (trailer.value ? 4 : 7))
const rig = computed(() => carrier.value && rigOf({
  look: carrier.value.look, icon: carrier.value.type.icon, org: carrier.value.type.org, [trailer.value ? 'trailer' : 'container']: { key: props.type.key, look: props.look },
}))
/** Steht immer nach rechts, so passen Links und Rechts zu Hinten und Vorne. */
function pose() {
  if (!marker.value || !rig.value) return
  const { hitch, axle } = rig.value
  poseRig(marker.value, rig.value, { heading: 90, tow: hitch === undefined ? undefined : pull(undefined, { x: 0, y: 0 }, 90, 0, hitch, 1, axle) })
}
onMounted(pose)
watch(rig, pose, { flush: 'post' })

const limit = (value: number) => Math.min(MAX_SHIFT, Math.max(-MAX_SHIFT, Math.round(value * 10) / 10))
/** @param right so viel weiter vorne @param down so viel tiefer oder, von oben, weiter rechts */
function shift(from: EquipmentLook, right: number, down: number) {
  emit('change', props.view === 'top' ? { shift: limit(from.shift - right), aside: limit(from.aside + down) } : { sideShift: limit(from.sideShift - right), lift: limit(from.lift - down) })
}
let grabbed: { x: number; y: number; look: EquipmentLook } | undefined
function grab(event: PointerEvent) {
  grabbed = { x: event.clientX, y: event.clientY, look: props.look }
  stage.value!.setPointerCapture(event.pointerId)
}
function drag(event: PointerEvent) {
  if (grabbed && stage.value!.hasPointerCapture(event.pointerId)) shift(grabbed.look, (event.clientX - grabbed.x) / SCALE.value, (event.clientY - grabbed.y) / SCALE.value)
}
const KEYS: Record<string, [number, number]> = { ArrowLeft: [-0.5, 0], ArrowRight: [0.5, 0], ArrowUp: [0, -0.5], ArrowDown: [0, 0.5] }
function key(event: KeyboardEvent) {
  const step = KEYS[event.key]
  if (!step) return
  event.preventDefault()
  shift(props.look, ...step)
}
</script>

<template>
  <div class="editor">
    <template v-if="carrier">
      <label v-if="usable.length > 1" class="pick">{{ trailer ? 'Hinter' : 'Auf' }}
        <select class="input" :value="carrier.type.key" @change="chosen = ($event.target as HTMLSelectElement).value">
          <option v-for="c in usable" :key="c.type.key" :value="c.type.key">{{ c.type.shortName }}{{ c.look ? ' (aus deinem Pack)' : '' }}</option>
        </select>
      </label>
      <div
        ref="stage" class="stage" :class="{ trailer }" tabindex="0" role="group" :aria-label="`Sitz von ${type.shortName}, mit den Pfeiltasten verschieben`" :style="{ '--vehicle-scale': SCALE }"
        @pointerdown="grab" @pointermove="drag" @pointerup="grabbed = undefined" @pointercancel="grabbed = undefined" @keydown="key"
      >
        <!-- eslint-disable-next-line vue/no-v-html -- eigene Zeichnung aus geprüften Zahlen und Bildnummern -->
        <div v-if="rig" ref="marker" class="marker-vehicle" v-html="rig.html" />
        <span class="front">vorne ▸</span>
      </div>
      <p class="muted">Ziehe {{ trailer ? 'den Anhänger' : 'den Behälter' }} im Bild an seinen Platz, oder stelle ihn mit den Reglern genau ein.</p>
    </template>
    <p v-else class="warn">{{ view === 'side' ? 'Kein passendes Fahrzeug ist in deinem Pack nur von der Seite gestaltet. Dieses Bild ist deshalb nur beim Kauf und in der Wache zu sehen. Größe und Sitz gelten, sobald es so ein Fahrzeug gibt.' : 'Alle passenden Fahrzeuge sind in deinem Pack nur von der Seite gestaltet. Auf der Karte ist dieses Bild von oben deshalb nicht zu sehen.' }}</p>
    <SeatControls :look="look" :view="view" :trailer="trailer" @change="emit('change', $event)" />
  </div>
</template>

<style scoped>
.editor { display: grid; gap: 10px; }
.pick { display: flex; align-items: center; gap: 8px; }
.stage { position: relative; height: 230px; overflow: hidden; background: linear-gradient(#6a6e72 0 0) center / 100% 76% no-repeat, #cfd8bd; border-radius: var(--radius); cursor: grab; touch-action: none; user-select: none; }
.stage:active { cursor: grabbing; }
.marker-vehicle { position: absolute; left: 50%; top: 50%; z-index: 0; width: 26px; height: 26px; margin: -13px 0 0 -13px; pointer-events: none; }
.trailer .marker-vehicle { left: 68%; }
.marker-vehicle :deep(> div) { animation: none; }
.front { position: absolute; right: 10px; bottom: 8px; padding: 1px 7px; border-radius: 6px; background: rgb(0 0 0 / 65%); color: #fff; font-size: 12px; pointer-events: none; }
.warn { margin: 0; color: var(--fms-3); }
p { margin: 0; }
</style>
