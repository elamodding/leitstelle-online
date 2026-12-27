<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { OwnMissionEntry } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Einen unpassenden Einsatz an das Team melden. */
const props = defineProps<{ mission: OwnMissionEntry }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const reason = ref('')
const busy = ref(false)

async function send() {
  busy.value = true
  const sent = await game.attempt(() => api.reportMission(props.mission.id, reason.value.trim()).then(() => true))
  busy.value = false
  if (!sent) return
  game.toast('Meldung an das Team gesendet', 'success')
  emit('close')
}
</script>

<template>
  <BaseDialog title="Einsatz melden" @close="emit('close')">
    <form id="mission-report" class="form" @submit.prevent="send">
      <p>„{{ mission.data.keyword }}“ von {{ mission.author }}: Das Team sieht sich den Einsatz an. Niemand sonst erfährt, wer gemeldet hat.</p>
      <label>Was ist nicht in Ordnung? <textarea v-model="reason" class="input" rows="4" maxlength="300" required /></label>
    </form>
    <template #footer><button class="btn btn-primary" form="mission-report" :disabled="busy || !reason.trim()">Meldung senden</button></template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; }
textarea { font: inherit; resize: vertical; }
</style>
