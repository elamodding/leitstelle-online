<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { TERRAIN_HINTS } from '@/lib/orgs'
import type { BuildingType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ type: BuildingType; alliance: boolean; position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const name = ref(`${props.type.name} ${[...game.buildings.values()].filter((b) => b.typeId === props.type.id && !!b.allianceId === props.alliance).length + 1}`)
const equipment = computed(() => {
  const { beds, cells, departments, staff, classrooms, seats } = props.type.capacity
  return [
    props.type.baseSlots && `${props.type.baseSlots} Stellplätze`,
    staff.length && `${staff.reduce((sum, s) => sum + s.count, 0)} Personen Grundpersonal`,
    classrooms && `${classrooms} Lehrsäle mit je ${seats} Plätzen`,
    beds && `${beds} Betten`,
    departments.length && `Fachabteilungen ${departments.join(' und ')}`,
    cells && `${cells} Zellen`,
  ].filter(Boolean).join(', ')
})
/** Verbundsgebäude zahlt die Kasse. */
const funds = computed(() => (props.alliance ? game.alliance?.treasury : game.me?.credits) ?? 0)
const price = computed(() => game.buildingPrice(props.type, props.alliance))
const busy = ref(false)

async function build() {
  busy.value = true
  const building = await game.attempt(() =>
    (props.alliance ? api.buildForAlliance : api.build)(props.type.key, name.value, props.position.lat, props.position.lon),
  )
  busy.value = false
  if (building) {
    game.apply({ type: 'building.updated', at: '', data: building })
    game.placing = null
    game.focusOn(building.lat, building.lon, 13)
    game.dialog = { kind: 'building', id: building.id }
    emit('close')
  }
}
</script>

<template>
  <BaseDialog :title="`${type.name} ${alliance ? 'für den Verbund ' : ''}bauen`" @close="emit('close')">
    <form id="build" class="form" @submit.prevent="build">
      <label>Name des Gebäudes <input v-model="name" class="input" maxlength="60" required /></label>
      <p>
        Kosten: <strong>{{ formatNumber(price) }} Credits</strong>, {{ equipment }}.
        {{ alliance ? 'Verbundskasse' : 'Dein Guthaben' }}: {{ formatNumber(funds) }} Credits.
      </p>
      <p v-if="type.capacity.terrain">Standort: {{ TERRAIN_HINTS[type.capacity.terrain] }}.</p>
    </form>
    <template #footer>
      <button class="btn btn-primary" form="build" :disabled="busy || funds < price">
        {{ price ? `Für ${formatNumber(price)} Credits bauen` : 'Kostenlos bauen' }}
      </button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; }
</style>
