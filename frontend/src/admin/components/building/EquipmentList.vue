<script setup lang="ts">
import { isHome } from '@/lib/courses'
import { computed, ref } from 'vue'
import { KIND_NAMES, loadProblem } from '@/lib/equipment'
import { refittedType } from '@/lib/refit'
import type { Building, Equipment, EquipmentType, Vehicle } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import ConfirmButton from '../ConfirmButton.vue'

const props = defineProps<{ building: Building; vehicles: Vehicle[]; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const type = ref('')
const busy = ref(false)
const typeOf = (item: Equipment) => admin.equipmentType.get(item.typeId)
const own = computed(() => props.vehicles.filter((v) => v.buildingId === props.building.id))
const offers = computed(() => {
  const key = admin.buildingType.get(props.building.typeId)?.key ?? ''
  return (admin.choices?.equipmentTypes ?? []).filter((t) => t.active && t.allowedBuildings.includes(key))
})
const carrierOf = (item: Equipment) => own.value.find((v) => v.id === item.vehicleId)

function fits(item: Equipment, vehicle: Vehicle): boolean {
  const own = typeOf(item)
  const carrier = refittedType(admin.vehicleType.get(vehicle.typeId), vehicle, { refitTank: 0, refitPump: 0, refitSpeed: 0, refitLoad: admin.choices?.refitLoad ?? 0 })
  const loaded = props.building.equipment.filter((e) => e.vehicleId === vehicle.id && e.id !== item.id)
    .map(typeOf).filter((t): t is EquipmentType => !!t)
  return !!own && !!carrier && !loadProblem(own, carrier, loaded)
}
const targets = (item: Equipment) => own.value.filter((v) => v.id === item.vehicleId || (isHome(v) && fits(item, v)))

async function change(success: string, action: () => Promise<unknown>) {
  busy.value = true
  if (await admin.run(success, action)) emit('changed')
  busy.value = false
}
const add = () => change('Ausrüstung hinzugefügt', () => adminApi.addEquipment(props.building.id, type.value))
const load = (item: Equipment, event: Event) => change('Ausrüstung verladen',
  () => adminApi.loadEquipment(props.building.id, item.id, Number((event.target as HTMLSelectElement).value) || undefined))
const remove = (item: Equipment) => change('Ausrüstung entfernt', () => adminApi.deleteEquipment(props.building.id, item.id))
</script>

<template>
  <template v-if="offers.length || building.equipment.length">
    <h3>Ausrüstung <span class="muted">{{ building.equipment.length }}</span></h3>
    <div v-if="building.equipment.length" class="scroll">
      <table class="table">
        <thead><tr><th>Bezeichnung</th><th>Art</th><th>Verladen auf</th><th v-if="editable">Aktionen</th></tr></thead>
        <tbody>
          <tr v-for="item in building.equipment" :key="item.id">
            <td>{{ typeOf(item)?.shortName ?? item.typeId }}</td>
            <td>{{ typeOf(item) ? KIND_NAMES[typeOf(item)!.kind] : '' }}</td>
            <td>
              <select v-if="editable" class="input" :value="item.vehicleId ?? ''" :disabled="busy" :aria-label="`${typeOf(item)?.shortName} verladen auf`" @change="load(item, $event)">
                <option value="">nicht verladen</option>
                <option v-for="v in targets(item)" :key="v.id" :value="v.id">{{ v.callsign }} · {{ admin.vehicleType.get(v.typeId)?.shortName }}</option>
              </select>
              <template v-else>{{ carrierOf(item)?.callsign ?? 'nicht verladen' }}</template>
            </td>
            <td v-if="editable"><ConfirmButton small title="Ausrüstung entfernen" :text="`„${typeOf(item)?.shortName}“ entfernen?`" :disabled="busy" @confirm="remove(item)">Entfernen</ConfirmButton></td>
          </tr>
        </tbody>
      </table>
    </div>
    <form v-if="editable && offers.length" class="actions" @submit.prevent="add">
      <select v-model="type" class="input type" aria-label="Ausrüstung" required>
        <option value="" disabled>Ausrüstung wählen</option>
        <option v-for="t in offers" :key="t.key" :value="t.key">{{ t.shortName }} · {{ t.name }}</option>
      </select>
      <button class="btn" :disabled="busy || !type">Ausrüstung hinzufügen</button>
    </form>
  </template>
</template>

<style scoped>
.type { width: auto; }
</style>
