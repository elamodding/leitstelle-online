<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { poseAt } from '@/lib/route'
import type { Vehicle } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import FmsBadge from './FmsBadge.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const search = ref('')
const collapsed = ref(new Set<number>())

const stations = computed(() => {
  const text = search.value.trim().toLowerCase()
  const vehicles = [...game.vehicles.values()]
  return [...game.buildings.values()]
    .filter((b) => `${b.name} ${b.place}`.toLowerCase().includes(text))
    .map((building) => ({ building, vehicles: vehicles.filter((v) => v.buildingId === building.id) }))
})

function toggle(id: number) {
  if (!collapsed.value.delete(id)) collapsed.value.add(id)
}

/** Zentriert die Karte auf die aktuelle Position und zeigt die Route. */
function locate(vehicle: Vehicle) {
  const position = vehicle.route && vehicle.departAt
    ? poseAt(vehicle.route, game.serverNow() - new Date(vehicle.departAt).getTime())
    : vehicle
  game.selectedVehicleId = vehicle.id
  game.focusOn(position.lat, position.lon)
}
</script>

<template>
  <BasePanel title="Wachen">
    <template #actions>
      <button
        v-for="type in game.buildingTypes" :key="type.id" class="btn btn-small btn-primary"
        @click="game.placing = type"
      >
        {{ type.name }} bauen
      </button>
      <input v-model="search" class="input find" type="search" placeholder="Wachen suchen" aria-label="Wachen suchen" />
    </template>
    <section v-for="{ building, vehicles } in stations" :key="building.id">
      <div class="station">
        <button class="link name" :aria-expanded="!collapsed.has(building.id)" @click="toggle(building.id)">
          <OrgIcon :org="game.buildingType.get(building.typeId)?.org ?? 'fire'" :size="14" />
          {{ building.name }} <span class="muted">{{ vehicles.length }}/{{ building.slots }}</span>
        </button>
        <button class="btn btn-small" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
      </div>
      <ul v-if="!collapsed.has(building.id)">
        <li v-for="vehicle in vehicles" :key="vehicle.id">
          <FmsBadge :status="vehicle.status" />
          <button class="link" title="Auf der Karte zeigen" @click="locate(vehicle)">{{ vehicle.callsign }}</button>
          <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</span>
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
.find { width: 130px; padding: 2px 8px; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.name .muted { font-weight: 400; }
ul { margin: 0; padding: 4px 8px 8px 20px; list-style: none; }
li { display: flex; align-items: center; gap: 8px; padding: 3px 0; }
</style>
