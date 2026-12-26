<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isHome } from '@/lib/courses'
import { fittedType } from '@/lib/drone'
import { notReadyReason } from '@/lib/staff'
import type { Vehicle } from '@/lib/types'

/** Mit oder ohne Drohne ausrücken. Umstellen geht nur auf der Wache. */
const props = defineProps<{ vehicle: Vehicle }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const type = computed(() => game.vehicleType.get(props.vehicle.typeId))
const reason = computed(() => notReadyReason(props.vehicle, type.value && fittedType(type.value, props.vehicle), [...game.trainings]))
const options = computed(() => [
  { drone: true, label: 'Mit Drohne', seats: Math.min(type.value?.capabilities.droneSeats ?? 0, type.value?.maxCrew ?? 0) },
  { drone: false, label: 'Ohne Drohne', seats: type.value?.maxCrew ?? 0 },
])

async function choose(drone: boolean) {
  if (busy.value || (props.vehicle.drone !== false) === drone) return
  busy.value = true
  const before = props.vehicle.status
  const changed = await game.attempt(() => api.setDrone(props.vehicle.id, drone))
  if (changed) {
    game.apply({ type: 'vehicle.status', at: '', data: changed })
    emit('changed')
    // Im Alarmfenster verschwindet es sonst ohne Erklärung.
    if (props.vehicle.status === 6 && before === 2) game.toast(`${props.vehicle.callsign}: ${reason.value || 'So nicht einsatzbereit'}. In den Fahrzeugdetails stellst du es zurück.`, 'error')
  }
  busy.value = false
}
</script>

<template>
  <span class="switch" role="group" :aria-label="`${vehicle.callsign}: mit oder ohne Drohne`">
    <button
      v-for="o in options" :key="o.label" type="button" :aria-pressed="(vehicle.drone !== false) === o.drone" :disabled="busy || !isHome(vehicle)"
      :title="`${o.label}, bis zu ${o.seats} Kräfte`" @click.stop.prevent="choose(o.drone)"
    >{{ o.label }} <small>bis {{ o.seats }}</small></button>
  </span>
</template>

<style scoped>
.switch { display: inline-flex; width: fit-content; border: 1px solid var(--line); border-radius: var(--radius); overflow: hidden; }
button { min-height: 30px; padding: 3px 9px; background: var(--track); border: 0; color: var(--text-muted); font-size: 13px; }
button + button { border-left: 1px solid var(--line); }
button[aria-pressed='true'] { background: #f1efea; color: #131313; font-weight: 600; }
button:disabled { cursor: not-allowed; }
small { font-size: 11px; font-weight: 400; }
@media (pointer: coarse) { button { min-height: 40px; } }
</style>
