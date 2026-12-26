<script setup lang="ts">
import { ref } from 'vue'
import { useGame, type Placing } from '@/game'
import { api } from '@/lib/api'
import { formatSpan, formatKm, formatNumber } from '@/lib/format'
import BaseDialog from './BaseDialog.vue'

/** Bestätigung, bevor ein Verbandsevent an der gewählten Stelle beginnt. */
const props = defineProps<{ plan: Extract<Placing, { kind: 'event' }>; position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)

async function start() {
  busy.value = true
  const { name, radius, minutes, price } = props.plan
  const result = await game.attempt(() => api.startAllianceEvent({ name, radius, minutes, price, ...props.position }))
  busy.value = false
  if (!result) return
  game.placing = null
  emit('close')
}
</script>

<template>
  <BaseDialog :title="`Event starten: ${plan.name}`" @close="emit('close')">
    <div class="body">
      <p>
        {{ formatSpan(plan.minutes * 60) }} lang entstehen im Umkreis von {{ formatKm(plan.radius) }} um diese Stelle Einsätze für den ganzen Verbund.
      </p>
      <p>{{ plan.price ? `Aus der Verbundskasse gehen ${formatNumber(plan.price)} Credits ab.` : 'Das Event kostet nichts.' }} Alle Mitglieder bekommen Bescheid.</p>
    </div>
    <template #footer>
      <button class="btn btn-primary" :disabled="busy" @click="start">Event starten</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 16px; }
</style>
