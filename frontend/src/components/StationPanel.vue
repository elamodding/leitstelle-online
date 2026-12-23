<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { isUnfinished, remaining } from '@/lib/construction'
import { formatDuration } from '@/lib/format'
import { notReadyReason } from '@/lib/staff'
import type { Building, Org } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import BuildMenu from './BuildMenu.vue'
import FmsBadge from './FmsBadge.vue'
import MusterLine from './MusterLine.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const search = ref('')
/** Eingeschaltete Filter. Leer = alle anzeigen. */
type Filter = Org | 'school' | 'alliance'
const filters = ref(new Set<Filter>())
const TABS: { key: Filter; label: string }[] = [
  { key: 'fire', label: 'Feuerwehr' },
  { key: 'ems', label: 'Rettung' },
  { key: 'police', label: 'Polizei' },
  { key: 'thw', label: 'Katastrophenschutz' },
  { key: 'water', label: 'Wasserrettung' },
  { key: 'mountain', label: 'Bergrettung' },
  { key: 'sea', label: 'Seenotrettung' },
  { key: 'school', label: 'Schulen' },
  { key: 'alliance', label: 'Verbund' },
]
const collapsed = ref(new Set<number>())

const orgOf = (b: Building) => game.buildingType.get(b.typeId)?.org ?? 'fire'
const stations = computed(() => {
  const text = search.value.trim().toLowerCase()
  const vehicles = [...game.vehicles.values()]
  return [...game.buildings.values()]
    .filter((b) => !filters.value.size || filters.value.has(orgOf(b)) || (filters.value.has('school') && b.classrooms > 0)
      || (filters.value.has('alliance') && !!b.allianceId))
    .filter((b) => `${b.name} ${b.place}`.toLowerCase().includes(text))
    .map((building) => ({ building, vehicles: vehicles.filter((v) => v.buildingId === building.id) }))
})

function toggle(id: number) {
  if (!collapsed.value.delete(id)) collapsed.value.add(id)
}

function toggleFilter(key: Filter) {
  if (!filters.value.delete(key)) filters.value.add(key)
}
</script>

<template>
  <BasePanel title="Wachen">
    <template #actions>
      <BuildMenu />
      <input v-model="search" class="input find" type="search" placeholder="Wachen suchen" aria-label="Wachen suchen" />
    </template>
    <template #toolbar>
      <div class="filter" role="group" aria-label="Wachen filtern">
        <button v-for="{ key, label } in TABS" :key="key" class="btn btn-small" :class="{ on: filters.has(key) }" :aria-pressed="filters.has(key)" @click="toggleFilter(key)">{{ label }}</button>
        <button class="btn btn-small all" :disabled="!filters.size" @click="filters.clear()">Alle anzeigen</button>
      </div>
    </template>
    <section v-for="{ building, vehicles } in stations" :key="building.id">
      <div class="station">
        <button class="link name" :aria-expanded="!collapsed.has(building.id)" @click="toggle(building.id)">
          <OrgIcon :org="orgOf(building)" :size="14" />
          {{ building.name }} <span class="muted">
            <template v-if="building.allianceId">Verbund · </template>
            <template v-if="building.volunteer">FF · </template>
            <template v-if="building.constructions.length"><span class="work">{{ isUnfinished(building) ? 'im Bau' : 'Ausbau' }}, noch {{ formatDuration(remaining(building.constructions[0]!, game.now)) }}</span> </template>
            <template v-if="building.slots">{{ vehicles.length }}/{{ building.slots }}</template>
            <template v-if="building.personnelCapacity"> · Personal {{ building.personnel }}/{{ building.personnelCapacity }}</template>
            <template v-if="building.classrooms">Lehrgänge {{ building.courses.length }}/{{ building.classrooms }}</template>
            <template v-if="building.beds"> Betten {{ building.occupied }}/{{ building.beds }}</template>
            <template v-if="building.cells"> · Zellen {{ building.occupied }}/{{ building.cells }}</template>
          </span>
        </button>
        <button class="btn btn-small" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
      </div>
      <MusterLine :building="building" />
      <ul v-if="building.slots && !collapsed.has(building.id)">
        <li v-for="vehicle in vehicles" :key="vehicle.id">
          <FmsBadge :status="game.statusOf(vehicle)" />
          <button class="link" title="Auf der Karte zeigen" @click="game.locate(vehicle)">{{ vehicle.callsign }}</button>
          <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</span>
          <button class="btn btn-small more" :aria-label="`${vehicle.callsign}: Details`" @click="game.dialog = { kind: 'vehicle', id: vehicle.id }">Details</button>
          <small v-if="vehicle.status === 6" class="reason">{{ notReadyReason(vehicle, game.vehicleType.get(vehicle.typeId), game.trainings) }}</small>
        </li>
        <li v-if="!vehicles.length" class="muted">Noch keine Fahrzeuge. Kaufe das erste unter „Details“.</li>
      </ul>
    </section>
    <p v-if="!stations.length" class="empty">
      {{ game.buildings.size ? 'Keine Wache gefunden.' : 'Du hast noch keine Wache.' }}
    </p>
  </BasePanel>
</template>

<style scoped>
.find { flex: 0 1 130px; min-width: 0; padding: 2px 8px; }
.filter { display: flex; flex-wrap: wrap; gap: 3px; padding: 5px 8px; border-bottom: 1px solid var(--line); }
.on, .on:hover { background: #2b7a3a; border-color: #2b7a3a; color: #fff; }
.all { margin-left: auto; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.name .muted { font-weight: 400; }
ul { margin: 0; padding: 4px 8px 8px 20px; list-style: none; }
.work { color: #e0a526; }
.more { margin-left: auto; }
.reason { flex-basis: 100%; padding-left: 28px; color: var(--fms-3); }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 3px 0; }
@media (max-width: 700px) { .filter { flex-wrap: nowrap; overflow-x: auto; } .filter .btn { flex: none; } }
</style>
