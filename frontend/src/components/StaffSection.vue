<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { useSorting } from '@/lib/sorting'
import { trainingName } from '@/lib/staff'
import type { Building, Member } from '@/lib/types'
import SortHeader from './SortHeader.vue'

/** Personal einer Wache: einstellen, entlassen, Ausbildungen und Einteilung sehen. */
const props = defineProps<{ building: Building; members: Member[]; loaded: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const count = ref(1)
const confirming = ref(false)
const selected = ref(new Set<number>())

const space = computed(() => props.building.personnelCapacity - props.building.personnel)
const price = computed(() => count.value * game.limits.hireCost)
const valid = computed(() => Number.isInteger(count.value) && count.value >= 1 && count.value <= Math.min(50, space.value))
const minimum = computed(() =>
  (game.buildingType.get(props.building.typeId)?.capacity.staff ?? []).reduce((sum, s) => sum + s.count, 0),
)
const vehicleOf = (m: Member) => game.vehicles.get(m.vehicleId ?? 0)
const trainingsOf = (m: Member) => m.trainings.map((t) => trainingName(t, game.trainings)).join(', ')
const away = (m: Member) => {
  const vehicle = vehicleOf(m)
  return !!m.course || (!!vehicle && vehicle.status !== 2 && vehicle.status !== 6)
}
const { sorted, sortBy, ariaSort } = useSorting(
  computed(() => props.members),
  { name: (m) => m.name, trainings: trainingsOf, vehicle: (m) => vehicleOf(m)?.callsign ?? '' },
  'name',
)
const chosen = computed(() => props.members.filter((m) => selected.value.has(m.id) && !away(m)))

function toggle(member: Member) {
  if (!selected.value.delete(member.id)) selected.value.add(member.id)
}

async function run(action: () => Promise<void>) {
  busy.value = true
  await game.attempt(action)
  busy.value = false
  emit('changed')
}
const hire = () => run(() => api.hire(props.building.id, count.value))
async function dismiss() {
  if (!confirming.value) {
    confirming.value = true
    return
  }
  confirming.value = false
  await run(() => api.dismiss(props.building.id, chosen.value.map((m) => m.id)))
  selected.value = new Set()
}
</script>

<template>
  <h3>Personal <span class="muted">{{ building.personnel }} von {{ building.personnelCapacity }} Plätzen belegt</span></h3>
  <form class="bar" @submit.prevent="hire">
    <label>Anzahl <input v-model.number="count" class="input count" type="number" min="1" :max="Math.min(50, space)" :disabled="!space" /></label>
    <button class="btn btn-primary" :disabled="busy || !valid || (game.me?.credits ?? 0) < price">
      Einstellen{{ valid ? ` für ${formatNumber(price)} Credits` : '' }}
    </button>
    <button type="button" class="btn dismiss" :disabled="busy || !chosen.length" @click="dismiss" @blur="confirming = false">{{ confirming ? `${chosen.length} wirklich entlassen?` : `Ausgewählte entlassen (${chosen.length})` }}</button>
  </form>
  <p v-if="minimum" class="text muted">Entlassen geht nur, solange danach mindestens {{ minimum }} Personen hier bleiben.</p>
  <table class="table">
    <thead>
      <tr>
        <th scope="col"><span class="sr">Auswahl</span></th>
        <SortHeader :sort="ariaSort('name')" @sort="sortBy('name')">Name</SortHeader>
        <SortHeader :sort="ariaSort('trainings')" @sort="sortBy('trainings')">Ausbildungen</SortHeader>
        <SortHeader :sort="ariaSort('vehicle')" @sort="sortBy('vehicle')">Einteilung</SortHeader>
      </tr>
    </thead>
    <tbody>
      <tr v-for="member in sorted" :key="member.id">
        <td>
          <input type="checkbox" :checked="selected.has(member.id) && !away(member)" :disabled="away(member)" :aria-label="`${member.name} auswählen`" @change="toggle(member)" />
        </td>
        <td>{{ member.name }}</td>
        <td>
          {{ trainingsOf(member) || '–' }}
          <small v-if="member.course && member.courseEndsAt" class="course">
            Im Lehrgang {{ trainingName(member.course, game.trainings) }}, noch {{ formatDuration((new Date(member.courseEndsAt).getTime() - game.now) / 1000) }}
          </small>
        </td>
        <td>{{ vehicleOf(member)?.callsign ?? 'frei' }}</td>
      </tr>
    </tbody>
  </table>
  <p v-if="!members.length" class="empty">{{ loaded ? 'Noch kein Personal.' : 'Personal wird geladen …' }}</p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 0 10px 8px; }
.count { width: 72px; padding: 4px 6px; }
.dismiss { margin-left: auto; }
.text { padding: 0 10px 8px; }
.course { display: block; color: var(--fms-3); }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
</style>
