<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import FmsBadge from '@/components/FmsBadge.vue'
import DutyFields from '@/components/DutyFields.vue'
import { dutyText } from '@/lib/duty'
import type { Building, DutyHours, Vehicle } from '@/lib/types'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import ConfirmButton from '../ConfirmButton.vue'

const props = defineProps<{ vehicle: Vehicle; targets: Building[]; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const callsign = ref('')
const station = ref(0)
const busy = ref(false)
watch(() => props.vehicle.callsign, (value) => (callsign.value = value), { immediate: true })
const renamed = computed(() => callsign.value.trim() !== '' && callsign.value.trim() !== props.vehicle.callsign)
const away = computed(() => props.vehicle.missionId !== undefined || props.vehicle.stagingId !== undefined || props.vehicle.status === 7 || props.vehicle.status === 8)

async function change(success: string, action: () => Promise<unknown>) {
  busy.value = true
  if (await admin.run(success, action)) emit('changed')
  busy.value = false
}
const rename = () => renamed.value && change('Funkrufname gespeichert', () => adminApi.renameVehicle(props.vehicle.id, callsign.value.trim()))
const relocate = () => change('Fahrzeug versetzt', () => adminApi.relocateVehicle(props.vehicle.id, station.value))
const duty = ref<DutyHours>()
watch(() => JSON.stringify(props.vehicle.duty), () => (duty.value = props.vehicle.duty), { immediate: true })
const saveDuty = () => change('Dienstzeit gespeichert', () => adminApi.setDuty(props.vehicle.id, duty.value))
const recall = () => change('Fahrzeug zurückgerufen', () => adminApi.recallVehicle(props.vehicle.id))
const reset = () => change('Fahrzeug zurückgesetzt', () => adminApi.resetVehicle(props.vehicle.id))
const remove = () => change('Fahrzeug gelöscht', () => adminApi.deleteVehicle(props.vehicle.id))
</script>

<template>
  <tr>
    <td><FmsBadge :status="vehicle.status" /></td>
    <td>
      <form v-if="editable" class="actions" @submit.prevent="rename">
        <input v-model="callsign" class="input callsign" maxlength="60" :aria-label="`Funkrufname von ${vehicle.callsign}`" />
        <button v-if="renamed" class="btn btn-small" :disabled="busy">Speichern</button>
      </form>
      <template v-else>{{ vehicle.callsign }}</template>
      <details v-if="editable">
        <summary>Dienst: {{ vehicle.duty ? dutyText(vehicle.duty) : 'rund um die Uhr' }}</summary>
        <form @submit.prevent="saveDuty">
          <DutyFields v-model="duty" />
          <button class="btn btn-small" :disabled="busy || duty?.days.length === 0">Dienstzeit speichern</button>
        </form>
      </details>
      <small v-else-if="vehicle.duty" class="muted">Dienst {{ dutyText(vehicle.duty) }}</small>
    </td>
    <td>{{ admin.vehicleType.get(vehicle.typeId)?.shortName ?? vehicle.typeId }}</td>
    <td class="num">{{ vehicle.crew }}</td>
    <td v-if="editable">
      <div class="actions">
        <template v-if="targets.length">
          <select v-model="station" class="input station" :aria-label="`Neue Wache für ${vehicle.callsign}`">
            <option :value="0" disabled>Wache wählen</option>
            <option v-for="b in targets" :key="b.id" :value="b.id">{{ b.name }}</option>
          </select>
          <button type="button" class="btn btn-small" :disabled="busy || !station || vehicle.status !== 2 || !!vehicle.stagingId" :title="vehicle.stagingId ? 'Steht im Bereitstellungsraum' : vehicle.status !== 2 ? 'Nur in Status 2' : undefined" @click="relocate">Versetzen</button>
        </template>
        <button type="button" class="btn btn-small" :disabled="busy || !away" @click="recall">Zurückrufen</button>
        <button type="button" class="btn btn-small" :disabled="busy" @click="reset">Zurücksetzen</button>
        <ConfirmButton small title="Fahrzeug löschen" :text="`„${vehicle.callsign}“ löschen?`" :disabled="busy" @confirm="remove">Löschen</ConfirmButton>
      </div>
    </td>
  </tr>
</template>

<style scoped>
.callsign { width: 220px; padding: 3px 6px; }
.station { width: auto; padding: 3px 6px; }
</style>
