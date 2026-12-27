<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import BaseDialog from './BaseDialog.vue'

/** Name und Bestätigung für einen neuen Bereitstellungsraum an der gewählten Stelle. */
const props = defineProps<{ position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const name = ref(game.placing?.kind === 'staging' ? game.placing.name : 'Bereitstellungsraum')
const busy = ref(false)

async function create() {
  busy.value = true
  const area = await game.attempt(() => api.createStaging(name.value.trim(), props.position))
  busy.value = false
  if (!area) return
  game.apply({ type: 'staging.updated', at: '', data: area })
  game.placing = null
  emit('close')
  game.dialog = { kind: 'staging', id: area.id }
}
</script>

<template>
  <BaseDialog title="Bereitstellungsraum einrichten" @close="emit('close')">
    <form id="staging" class="body" @submit.prevent="create">
      <label class="field">Name <input v-model="name" class="input" required maxlength="60" /></label>
      <p>
        Hierhin schickst du deine Fahrzeuge, egal wie weit weg ihre Wache ist. Sie stehen dann auf Status 2, fahren von hier zu Einsätzen und kommen danach
        wieder hierher zurück, bis du sie heimschickst oder den Raum auflöst.
      </p>
      <p class="muted">Der Raum kostet nichts. Er steht an der Straße, die der gewählten Stelle am nächsten liegt.</p>
    </form>
    <template #footer>
      <button class="btn" @click="emit('close')">Andere Stelle</button>
      <button class="btn btn-primary" form="staging" :disabled="busy || !name.trim()">Einrichten</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 16px; }
.field { display: grid; gap: 4px; }
p { margin: 0; }
</style>
