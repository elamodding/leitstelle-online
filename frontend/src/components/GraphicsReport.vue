<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import BaseDialog from './BaseDialog.vue'

/** Unpassende Bilder oder Töne an das Team melden. */
const props = defineProps<{ target: { userId: number } | { packId: number } | { soundPackId: number }; name: string }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const reason = ref('')
const busy = ref(false)

async function send() {
  busy.value = true
  const sent = await game.attempt(() => ('soundPackId' in props.target ? api.reportSoundPack(props.target.soundPackId, reason.value.trim()) : api.reportGraphics(props.target, reason.value.trim())).then(() => true))
  busy.value = false
  if (!sent) return
  game.toast('Meldung an das Team gesendet', 'success')
  emit('close')
}
</script>

<template>
  <BaseDialog :title="'soundPackId' in target ? 'Soundpack melden' : 'Gestaltung melden'" @close="emit('close')">
    <form id="graphics-report" class="form" @submit.prevent="send">
      <p>{{ name }}: Das Team {{ 'soundPackId' in target ? 'hört sich die Töne an' : 'sieht sich die Bilder an' }}. Niemand sonst erfährt, wer gemeldet hat.</p>
      <label>Was ist nicht in Ordnung? <textarea v-model="reason" class="input" rows="4" maxlength="300" required /></label>
    </form>
    <template #footer><button class="btn btn-primary" form="graphics-report" :disabled="busy || !reason.trim()">Meldung senden</button></template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; }
textarea { font: inherit; resize: vertical; }
</style>
