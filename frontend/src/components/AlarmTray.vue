<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import type { TravelTime, Vehicle } from '@/lib/types'
import PrealertTag from './PrealertTag.vue'
import UiIcon from './UiIcon.vue'

/** Was gleich alarmiert wird. Ein Druck auf ein Fahrzeug nimmt es wieder heraus. */
const props = defineProps<{ vehicles: Vehicle[]; times: ReadonlyMap<number, TravelTime>; immediate?: boolean }>()
const emit = defineEmits<{ remove: [vehicle: Vehicle]; clear: [] }>()
const game = useGame()
const seconds = (v: Vehicle) => props.times.get(v.id)?.seconds
const sorted = computed(() => [...props.vehicles].sort((a, b) => (seconds(a) ?? Infinity) - (seconds(b) ?? Infinity) || a.id - b.id))
const span = computed(() => {
  const known = sorted.value.map(seconds).filter((s) => s !== undefined)
  if (!known.length) return ''
  const first = formatDuration(known[0]!)
  return known.length === 1 ? `Fahrzeit ${first}` : `erstes nach ${first}, letztes nach ${formatDuration(known[known.length - 1]!)}`
})
</script>

<template>
  <div class="tray">
    <p><b>{{ vehicles.length }} {{ vehicles.length === 1 ? 'Fahrzeug' : 'Fahrzeuge' }}</b> {{ span }}</p>
    <ul aria-label="Ausgewählte Fahrzeuge">
      <li v-for="v in sorted" :key="v.id">
        <button type="button" class="btn btn-small" :title="`${v.callsign} wieder abwählen`" @click="emit('remove', v)">{{ game.typeOf(v)?.shortName }} <span class="muted">{{ v.callsign }}</span><PrealertTag :vehicle="v" /><span v-if="v.missionId" class="later" :title="immediate ? 'Verlässt seinen jetzigen Einsatz' : 'Kommt nach seinem jetzigen Einsatz'">{{ immediate ? 'sofort' : 'danach' }}</span> <UiIcon name="close" :size="11" /></button>
      </li>
    </ul>
    <button v-if="vehicles.length > 1" type="button" class="btn btn-small" @click="emit('clear')">Alle abwählen</button>
  </div>
</template>

<style scoped>
.tray { display: flex; flex: 1 0 100%; align-items: center; gap: 6px 14px; min-width: 0; }
p { flex: none; font-variant-numeric: tabular-nums; }
b { margin-right: 6px; color: #fff; font: 700 18px/1 var(--font-head); }
ul { display: flex; flex: 1; gap: 4px; min-width: 0; margin: 0; padding: 0 0 2px; overflow-x: auto; list-style: none; }
.later { margin-left: 6px; padding: 0 5px; border-radius: 3px; background: var(--brand-red); color: #fff; font-size: 11px; }
li { flex: none; }
@media (max-width: 700px) { .tray { flex-direction: column; align-items: stretch; } }
</style>
