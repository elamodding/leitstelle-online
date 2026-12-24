<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Building, Vehicle } from '@/lib/types'
import { useAdmin } from '../store'
import BuildingCreate from './building/BuildingCreate.vue'
import BuildingDetail from './building/BuildingDetail.vue'
import EquipmentList from './building/EquipmentList.vue'
import VehicleList from './building/VehicleList.vue'

/** Gebäude eines Spielers oder Verbunds samt Fahrzeugen. Genau eines von `userId` und `allianceId` ist gesetzt. */
const props = defineProps<{
  buildings: Building[]
  vehicles?: Vehicle[]
  userId?: number
  allianceId?: number
  editable: boolean
}>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const selectedId = ref<number>()
const creating = ref(false)
const selected = computed(() => props.buildings.find((b) => b.id === selectedId.value))
/** Verbundsgebäude haben weder Fahrzeuge noch Personal. */
const stations = computed(() => props.allianceId === undefined)
const vehicleCount = (building: Building) => props.vehicles?.filter((v) => v.buildingId === building.id).length ?? 0

function created(id: number) {
  creating.value = false
  selectedId.value = id
  emit('changed')
}

function deleted() {
  selectedId.value = undefined
  emit('changed')
}
</script>

<template>
  <div class="editor">
    <div v-if="editable" class="actions">
      <button type="button" class="btn btn-primary" @click="creating = true">Gebäude anlegen</button>
    </div>
    <BuildingCreate v-if="creating" :user-id="userId" :alliance-id="allianceId" :buildings="buildings" @created="created" @close="creating = false" />
    <div v-if="buildings.length" class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th>Name</th><th>Typ</th><th>Ort</th><th class="num">Stufe</th>
            <th v-if="stations" class="num">Fahrzeuge</th><th v-if="stations" class="num">Personal</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="building in buildings" :key="building.id" :class="{ active: building.id === selectedId }">
            <td><button type="button" class="link" :aria-expanded="building.id === selectedId" @click="selectedId = building.id === selectedId ? undefined : building.id">{{ building.name }}</button></td>
            <td>{{ admin.buildingType.get(building.typeId)?.name ?? building.typeId }}</td>
            <td>{{ building.place }}</td>
            <td class="num">{{ building.level }}</td>
            <td v-if="stations" class="num">{{ vehicleCount(building) }} / {{ building.slots }}</td>
            <td v-if="stations" class="num">{{ building.personnel }} / {{ building.personnelCapacity }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">Keine Gebäude.</p>
    <section v-if="selected" :key="selected.id" class="box" :aria-label="selected.name">
      <div class="actions">
        <h3>{{ selected.name }}</h3>
        <button type="button" class="btn btn-small close" @click="selectedId = undefined">Schließen</button>
      </div>
      <BuildingDetail :building="selected" :buildings="buildings" :editable="editable" @changed="emit('changed')" @deleted="deleted" />
      <VehicleList v-if="stations && vehicles && selected.slots" :building="selected" :buildings="buildings" :vehicles="vehicles" :editable="editable" @changed="emit('changed')" />
      <EquipmentList v-if="stations && vehicles && selected.slots" :building="selected" :vehicles="vehicles" :editable="editable" @changed="emit('changed')" />
    </section>
  </div>
</template>

<style scoped>
.editor { display: grid; gap: 12px; min-width: 0; }
.active td { background: var(--surface-3); }
.close { margin-left: auto; }
</style>
