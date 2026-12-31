<script setup lang="ts">
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import { useAdmin } from '../store'

/** Rückruf und Zurücksetzen eines Spielerfahrzeugs. */
const props = defineProps<{ id: number; callsign: string; status: number; stagingId?: number }>()
const emit = defineEmits<{ done: [] }>()
const admin = useAdmin()

async function recall() {
  if (await admin.run(`${props.callsign} fährt zurück`, () => adminApi.recallVehicle(props.id))) emit('done')
}
async function reset() {
  if (await admin.run(`${props.callsign} steht auf der Wache`, () => adminApi.resetVehicle(props.id))) emit('done')
}
</script>

<template>
  <span v-if="admin.can('LIVE_VEHICLES') || admin.can('PLAYERS_EDIT')" class="actions">
    <button class="btn btn-small" :disabled="status === 2 && !stagingId" @click="recall">Zur Wache zurückholen</button>
    <ConfirmButton small title="Auf Status 2 setzen" :text="`${callsign} sofort auf die Wache setzen? Ein laufender Transport wird abgebrochen.`" @confirm="reset">Auf Status 2 setzen</ConfirmButton>
  </span>
</template>
