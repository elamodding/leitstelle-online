<script setup lang="ts">
import { computed } from 'vue'
import { MAX_SHIFT, MAX_SIZE, MIN_SIZE } from '@/lib/graphics'
import type { EquipmentLook } from '@/lib/types'

/** Regler für Größe und Sitz eines Abrollbehälters oder Anhängers, jeweils für eine Ansicht. */
const props = defineProps<{ look: EquipmentLook; view: 'side' | 'top'; trailer: boolean }>()
const emit = defineEmits<{ change: [part: Partial<EquipmentLook>] }>()

const picture = computed(() => props.look[props.view]!)
const along = computed(() => (props.view === 'top' ? 'shift' : 'sideShift'))
const across = computed(() => (props.view === 'top' ? 'aside' : 'lift'))
const limit = (value: number, least: number, most: number) => Math.min(most, Math.max(least, Math.round(value * 100) / 100))
const move = (field: 'shift' | 'sideShift' | 'aside' | 'lift', value: number) => emit('change', { [field]: limit(value, -MAX_SHIFT, MAX_SHIFT) })
const size = (value: number) => emit('change', { [props.view]: { ...picture.value, size: limit(value, MIN_SIZE, MAX_SIZE) } })
/** Eine Zeile je Regler. Die Beschriftung der Enden sagt, wohin er schiebt. */
const rows = computed(() => [
  { label: 'Größe', less: 'kleiner', more: 'größer', shown: `${Math.round(picture.value.size * 100)} %`, value: picture.value.size, min: MIN_SIZE, max: MAX_SIZE, step: 0.05, set: size },
  {
    label: props.trailer ? 'Abstand zum Fahrzeug' : 'Vor und zurück', less: props.trailer ? 'näher' : 'nach vorne', more: props.trailer ? 'weiter weg' : 'nach hinten',
    shown: show(props.look[along.value]), value: props.look[along.value], min: -MAX_SHIFT, max: MAX_SHIFT, step: 0.5, set: (v: number) => move(along.value, v),
  },
  {
    label: props.view === 'top' ? 'Links und rechts' : 'Hoch und runter', less: props.view === 'top' ? 'nach links' : 'nach unten', more: props.view === 'top' ? 'nach rechts' : 'nach oben',
    shown: show(props.look[across.value]), value: props.look[across.value], min: -MAX_SHIFT, max: MAX_SHIFT, step: 0.5, set: (v: number) => move(across.value, v),
  },
])
function show(value: number) {
  return value ? `${value > 0 ? '+' : '−'}${Math.abs(value).toLocaleString('de-DE')}` : 'Mitte'
}
const seated = computed(() => picture.value.size === 1 && !props.look[along.value] && !props.look[across.value])
const reset = () => emit('change', { [props.view]: { ...picture.value, size: 1 }, [along.value]: 0, [across.value]: 0 })
</script>

<template>
  <div class="seat">
    <div v-for="r in rows" :key="r.label" class="line">
      <span class="name">{{ r.label }} <strong>{{ r.shown }}</strong></span>
      <button type="button" class="btn btn-small" :aria-label="`${r.label}: ${r.less}`" :disabled="r.value <= r.min" @click="r.set(r.value - r.step)">−</button>
      <label><input type="range" :min="r.min" :max="r.max" :step="r.step" :value="r.value" :aria-label="r.label" @input="r.set(Number(($event.target as HTMLInputElement).value))" />
        <span class="ends"><small>{{ r.less }}</small><small>{{ r.more }}</small></span></label>
      <button type="button" class="btn btn-small" :aria-label="`${r.label}: ${r.more}`" :disabled="r.value >= r.max" @click="r.set(r.value + r.step)">+</button>
    </div>
    <button type="button" class="btn btn-small reset" :disabled="seated" @click="reset">Größe und Sitz zurücksetzen</button>
  </div>
</template>

<style scoped>
.seat { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 10px 20px; align-items: start; }
.line { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: 4px 8px; align-items: start; }
.name { grid-column: 1 / -1; }
.line label { display: grid; gap: 2px; }
.line input { width: 100%; margin: 5px 0 0; }
.ends { display: flex; justify-content: space-between; color: var(--text-muted); }
.reset { justify-self: start; align-self: end; }
</style>
