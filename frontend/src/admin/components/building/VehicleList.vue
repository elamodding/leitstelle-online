<script setup lang="ts">
import { computed, ref } from 'vue'
import { baysOf, flexibleSlots, generalSlotsNeeded, needsBay } from '@/lib/equipment'
import type { Building, Vehicle } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import VehicleRow from './VehicleRow.vue'

const props = defineProps<{ building: Building; buildings: Building[]; vehicles: Vehicle[]; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const type = ref('')
const busy = ref(false)
const own = computed(() => props.vehicles.filter((v) => v.buildingId === props.building.id))
/** Belegte allgemeine Stellplätze, auf Wunsch mit einem weiteren Fahrzeug. Plätze aus Erweiterungen zählen nicht mit. */
function usedSlots(building: Building, extra?: string): number {
  const keys = props.vehicles.filter((v) => v.buildingId === building.id).map((v) => admin.vehicleType.get(v.typeId)?.key ?? '')
  const station = admin.buildingType.get(building.typeId)
  const equipment = building.equipment.map((e) => admin.equipmentType.get(e.typeId)).filter((t) => !!t && needsBay(t, station)).map((t) => t!.key)
  return generalSlotsNeeded(baysOf(building, station), extra ? [...keys, extra] : keys, equipment, flexibleSlots(building, station))
}
const used = computed(() => (Number.isFinite(usedSlots(props.building)) ? usedSlots(props.building) : own.value.length))
const full = computed(() => !!type.value && usedSlots(props.building, type.value) > Math.max(props.building.slots, used.value))
const offers = computed(() => {
  const key = admin.buildingType.get(props.building.typeId)?.key ?? ''
  return (admin.choices?.vehicleTypes ?? []).filter((t) => t.active && t.allowedBuildings.includes(key))
})

/** Andere Wachen mit freiem Stellplatz, zu denen der Fahrzeugtyp passt. */
function targets(vehicle: Vehicle): Building[] {
  const own = admin.vehicleType.get(vehicle.typeId)
  const allowed = own?.allowedBuildings ?? []
  return props.buildings.filter((b) => b.id !== props.building.id
    && allowed.includes(admin.buildingType.get(b.typeId)?.key ?? '')
    && usedSlots(b, own?.key) <= b.slots)
}

async function add() {
  busy.value = true
  if (await admin.run('Fahrzeug hinzugefügt', () => adminApi.addVehicle(props.building.id, type.value))) emit('changed')
  busy.value = false
}
</script>

<template>
  <h3>Fahrzeuge <span class="muted">{{ own.length }}, {{ used }} von {{ building.slots }} Stellplätzen belegt</span></h3>
  <div v-if="own.length" class="scroll">
    <table class="table">
      <thead><tr><th>Status</th><th>Funkrufname</th><th>Typ</th><th class="num">Besatzung</th><th v-if="editable">Aktionen</th></tr></thead>
      <tbody>
        <VehicleRow v-for="vehicle in own" :key="vehicle.id" :vehicle="vehicle" :targets="targets(vehicle)" :editable="editable" @changed="emit('changed')" />
      </tbody>
    </table>
  </div>
  <p v-else class="empty">Keine Fahrzeuge.</p>
  <form v-if="editable" class="actions" @submit.prevent="add">
    <select v-model="type" class="input type" aria-label="Fahrzeugtyp" required>
      <option value="" disabled>Fahrzeugtyp wählen</option>
      <option v-for="t in offers" :key="t.key" :value="t.key">{{ t.shortName }} · {{ t.name }}</option>
    </select>
    <button class="btn" :disabled="busy || full || !type">Fahrzeug hinzufügen</button>
    <span v-if="full" class="muted">Dafür ist kein Stellplatz frei</span>
  </form>
</template>

<style scoped>
.type { width: auto; }
</style>
