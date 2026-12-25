<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { isUnfinished } from '@/lib/construction'
import { formatNumber } from '@/lib/format'
import type { BuildingType } from '@/lib/types'
import AllianceSchools from './AllianceSchools.vue'
import OrgIcon from './OrgIcon.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const buildings = computed(() => [...game.buildings.values()].filter((b) => b.allianceId))
const buildable = computed(() => game.buildingTypes.filter((t) => game.has('allianceBuildings') && t.active && t.capacity.owner !== 'PLAYER' && game.canBuild(t)))

function build(type: BuildingType) {
  game.placing = { kind: 'building', name: type.name, type, alliance: true }
  emit('close')
}
</script>

<template>
  <div class="pane">
    <h3>Verbundsgebäude</h3>
    <div v-if="buildings.length" class="scroll">
      <table class="table cards">
        <thead><tr><th>Name</th><th>Typ</th><th>Ort</th><th>Belegung</th><th /></tr></thead>
        <tbody>
          <tr v-for="building in buildings" :key="building.id">
            <td class="main"><strong>{{ building.name }}</strong></td>
            <td>{{ game.buildingType.get(building.typeId)?.name }}</td>
            <td>{{ building.place }}</td>
            <td>
              <template v-if="isUnfinished(building)">im Bau</template>
              <template v-else-if="building.beds">Betten {{ building.occupied }}/{{ building.beds }}</template>
              <template v-else-if="building.cells">Zellen {{ building.occupied }}/{{ building.cells }}</template>
              <template v-else-if="building.classrooms">Lehrgänge {{ building.courses.length }}/{{ building.classrooms }}</template>
            </td>
            <td class="num">
              <button class="btn btn-small" :aria-label="`${building.name}: Details`" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="muted">Dein Verbund hat noch keine Gebäude.</p>

    <AllianceSchools />

    <template v-if="buildable.length">
      <h3>Neues Gebäude bauen</h3>
      <p class="muted">Die Verbundskasse zahlt. Stand: {{ formatNumber(game.alliance?.treasury ?? 0) }} Credits.</p>
      <div v-for="type in buildable" :key="type.id" class="card row">
        <OrgIcon :org="type.org" :size="16" />
        <span>{{ type.name }}</span>
        <span class="muted push">{{ formatNumber(game.buildingPrice(type, true)) }} Credits</span>
        <button class="btn btn-small btn-primary" :aria-label="`${type.name} bauen`" @click="build(type)">Bauen</button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
</style>
