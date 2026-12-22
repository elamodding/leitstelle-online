<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import type { Building, Org } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import BuildMenu from './BuildMenu.vue'
import FmsBadge from './FmsBadge.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const search = ref('')
/** Eingeschaltete Filter. Leer = alle anzeigen. */
const orgs = ref(new Set<Org>())
const TABS: { org: Org; label: string }[] = [
  { org: 'fire', label: 'Feuerwehr' },
  { org: 'ems', label: 'Rettung' },
  { org: 'police', label: 'Polizei' },
  { org: 'thw', label: 'Katastrophenschutz' },
]
const collapsed = ref(new Set<number>())

const orgOf = (b: Building) => game.buildingType.get(b.typeId)?.org ?? 'fire'
const stations = computed(() => {
  const text = search.value.trim().toLowerCase()
  const vehicles = [...game.vehicles.values()]
  return [...game.buildings.values()]
    .filter((b) => !orgs.value.size || orgs.value.has(orgOf(b)))
    .filter((b) => `${b.name} ${b.place}`.toLowerCase().includes(text))
    .map((building) => ({ building, vehicles: vehicles.filter((v) => v.buildingId === building.id) }))
})

function toggle(id: number) {
  if (!collapsed.value.delete(id)) collapsed.value.add(id)
}

function toggleOrg(org: Org) {
  if (!orgs.value.delete(org)) orgs.value.add(org)
}
</script>

<template>
  <BasePanel title="Wachen">
    <template #actions>
      <BuildMenu />
      <input v-model="search" class="input find" type="search" placeholder="Wachen suchen" aria-label="Wachen suchen" />
    </template>
    <template #toolbar>
      <div class="filter" role="group" aria-label="Wachen nach Organisation">
        <button v-for="{ org, label } in TABS" :key="org" class="btn btn-small" :class="{ on: orgs.has(org) }" :aria-pressed="orgs.has(org)" @click="toggleOrg(org)">{{ label }}</button>
        <button class="btn btn-small all" :disabled="!orgs.size" @click="orgs.clear()">Alle anzeigen</button>
      </div>
    </template>
    <section v-for="{ building, vehicles } in stations" :key="building.id">
      <div class="station">
        <button class="link name" :aria-expanded="!collapsed.has(building.id)" @click="toggle(building.id)">
          <OrgIcon :org="orgOf(building)" :size="14" />
          {{ building.name }} <span class="muted">
            <template v-if="building.slots">{{ vehicles.length }}/{{ building.slots }}</template>
            <template v-if="building.beds"> Betten {{ building.occupied }}/{{ building.beds }}</template>
            <template v-if="building.cells"> · Zellen {{ building.occupied }}/{{ building.cells }}</template>
          </span>
        </button>
        <button class="btn btn-small" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
      </div>
      <ul v-if="building.slots && !collapsed.has(building.id)">
        <li v-for="vehicle in vehicles" :key="vehicle.id">
          <FmsBadge :status="vehicle.status" />
          <button class="link" title="Auf der Karte zeigen" @click="game.locate(vehicle)">{{ vehicle.callsign }}</button>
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
.filter { display: flex; flex-wrap: wrap; gap: 3px; padding: 5px 8px; border-bottom: 1px solid var(--line); }
.on, .on:hover { background: #2b7a3a; border-color: #2b7a3a; color: #fff; }
.all { margin-left: auto; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.name .muted { font-weight: 400; }
ul { margin: 0; padding: 4px 8px 8px 20px; list-style: none; }
li { display: flex; align-items: center; gap: 8px; padding: 3px 0; }
</style>
