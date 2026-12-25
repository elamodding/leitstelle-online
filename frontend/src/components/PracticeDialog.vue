<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import BaseDialog from './BaseDialog.vue'
import GuidePicture from './GuidePicture.vue'

/** Abschied von der Übungsstadt: nach dem ersten Einsatz oder auf Wunsch. */
defineProps<{ finished?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const stations = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId).length)

async function end() {
  busy.value = true
  await game.endPractice()
  busy.value = false
}
</script>

<template>
  <BaseDialog :title="finished ? 'Übung geschafft!' : 'Übungsstadt verlassen?'" @close="emit('close')">
    <section class="page">
      <GuidePicture name="grow" />
      <p v-if="finished"><strong>Dein erster Einsatz ist geschafft.</strong> So läuft jeder: alarmieren, abarbeiten, Credits bekommen. Jetzt kannst du in deiner eigenen Stadt anfangen.</p>
      <p>Dabei verschwindet alles aus der Übungsstadt<template v-if="stations">: {{ stations === 1 ? 'deine Wache' : `deine ${formatNumber(stations)} Gebäude` }}, die Fahrzeuge, das Personal und die verdienten Credits</template>. Du bekommst wieder dein volles Startgeld und baust, wo du willst.</p>
    </section>
    <template #footer>
      <button class="btn" :disabled="busy" @click="emit('close')">Noch weiter üben</button>
      <button class="btn btn-primary glow" :disabled="busy" @click="end">Eigene Stadt beginnen</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.page { display: grid; gap: 12px; padding: 18px 20px 22px; font-size: 16px; line-height: 1.5; }
</style>
