<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { GlobalArea } from '../types'
import type { Drawing, Shapes } from './shapes'

/** Bereitstellungsraum einer laufenden globalen Lage: vorhandenen wählen, neuen einrichten oder keinen. */
const props = defineProps<{ missionId: number; keyword: string; areas: GlobalArea[]; shapes: Shapes }>()
const drawing = defineModel<Drawing>('drawing')
const emit = defineEmits<{ changed: []; reset: [shape: Drawing] }>()
const admin = useAdmin()
const NONE = 0
const NEW = -1

const current = computed(() => props.areas.find((a) => a.area.missionIds.includes(props.missionId))?.area)
const choice = ref(NONE)
const name = ref(`Bereitstellungsraum ${props.keyword}`.slice(0, 60))
const busy = ref(false)
watch(() => current.value?.id, (id) => (choice.value = id ?? NONE), { immediate: true })
watch(choice, (value) => {
  if (value === NEW) drawing.value = 'staging'
  else if (drawing.value === 'staging') drawing.value = undefined
})
onBeforeUnmount(() => {
  if (drawing.value === 'staging') drawing.value = undefined
  emit('reset', 'staging')
})

async function save() {
  const position = props.shapes.staging
  busy.value = true
  const done = await admin.run(choice.value === NONE ? 'Bereitstellungsraum entfernt' : 'Bereitstellungsraum gesetzt', () => choice.value === NEW && position
    ? adminApi.createStaging({ name: name.value.trim(), position, missionId: props.missionId })
    : adminApi.assignStaging(props.missionId, choice.value || undefined))
  busy.value = false
  if (!done) return
  drawing.value = undefined
  emit('reset', 'staging')
  emit('changed')
}
</script>

<template>
  <form class="area" @submit.prevent="save">
    <h3>Bereitstellungsraum</h3>
    <p>{{ current ? `„${current.name}“, ${current.address}` : 'Diese Lage hat noch keinen.' }}</p>
    <template v-if="admin.can('LIVE_STAGING')">
      <label class="field">Auswählen
        <select v-model="choice" class="input">
          <option :value="NONE">Keiner</option>
          <option v-for="{ area, vehicles } in areas" :key="area.id" :value="area.id">{{ area.name }} ({{ vehicles.length }} Fahrzeuge)</option>
          <option :value="NEW">Neuen Raum einrichten …</option>
        </select>
      </label>
      <template v-if="choice === NEW">
        <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
        <div class="actions">
          <button type="button" class="btn btn-small" :aria-pressed="drawing === 'staging'" @click="drawing = 'staging'">{{ shapes.staging ? 'Ort ändern' : 'Ort setzen' }}</button>
          <span class="muted">{{ shapes.staging ? `${shapes.staging.lat.toFixed(4)}, ${shapes.staging.lon.toFixed(4)}` : 'Klicke auf die Karte' }}</span>
        </div>
      </template>
      <small v-if="current && choice !== current.id" class="muted">{{ current.keep || current.missionIds.length > 1 ? 'Der bisherige Raum bleibt stehen.' : 'Der bisherige Raum schließt, seine Fahrzeuge fahren zu ihren Wachen zurück.' }}</small>
      <div class="actions"><button class="btn btn-primary" :disabled="busy || (choice === NEW ? !shapes.staging || !name.trim() : choice === (current?.id ?? NONE))">Übernehmen</button></div>
    </template>
  </form>
</template>

<style scoped>
.area { display: grid; gap: 8px; }
p { margin: 0; }
</style>
