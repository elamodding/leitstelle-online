<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import type { MajorTemplate } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Bestätigung, bevor eine Großlage an der gewählten Stelle beginnt. */
const props = defineProps<{ template: MajorTemplate; position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: []; started: [] }>()
const game = useGame()
const busy = ref(false)

async function start() {
  busy.value = true
  const result = await game.attempt(() => api.startMajor(props.template.key, props.position.lat, props.position.lon))
  busy.value = false
  if (!result) return
  game.placing = null
  game.focusOn(props.position.lat, props.position.lon, 13)
  emit('started')
  emit('close')
}
</script>

<template>
  <BaseDialog :title="`Großlage starten: ${template.keyword}`" @close="emit('close')">
    <div class="body">
      <p>{{ template.description }}</p>
      <p v-if="template.site">Diese Großlage liegt immer hier: <strong>{{ template.site.name }}</strong></p>
      <ul>
        <li v-for="r in template.requirements" :key="r.label">{{ formatNumber(r.required) }} {{ r.label }}</li>
      </ul>
      <p>
        Reine Arbeitszeit {{ formatDuration(template.durationSeconds) }}, Vergütung etwa
        <strong>{{ formatNumber(template.credits) }} Credits</strong>, geteilt nach eingesetzten Fahrzeugen.
      </p>
    </div>
    <template #footer>
      <button class="btn btn-primary" :disabled="busy" @click="start">Großlage starten</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 16px; }
ul { margin: 0; padding-left: 20px; }
</style>
