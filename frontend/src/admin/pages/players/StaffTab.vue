<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { PlayerDetail } from '../../types'
import StaffStation from './StaffStation.vue'

const props = defineProps<{ detail: PlayerDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const game = useGame()
const training = ref('')
const selected = ref<number[]>([])
const busy = ref(false)
const editable = computed(() => admin.can('PLAYERS_EDIT'))
const trainings = computed(() => admin.choices?.trainings ?? [])
const stations = computed(() => props.detail.buildings.filter((b) => b.personnelCapacity > 0))
const running = computed(() => props.detail.buildings.reduce((sum, b) => sum + b.courses.length, 0))
const membersOf = (id: number) => props.detail.personnel.filter((m) => m.buildingId === id)

/** `ids` fehlt: alle passenden Personen. */
async function teach(ids?: number[]) {
  busy.value = true
  const result = await admin.attempt(() => adminApi.teach(props.detail.account.id, training.value, ids))
  busy.value = false
  if (!result) return
  game.toast(`Neu ausgebildet: ${result.count}`, 'success')
  selected.value = []
  emit('changed')
}

async function finish() {
  if (await admin.run('Lehrgänge beendet', () => adminApi.finishCourses(props.detail.account.id))) emit('changed')
}
</script>

<template>
  <div class="staff">
    <div v-if="editable" class="actions">
      <select v-model="training" class="input training" aria-label="Ausbildung">
        <option value="" disabled>Ausbildung wählen</option>
        <option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
      </select>
      <button type="button" class="btn" :disabled="busy || !training || !selected.length" @click="teach(selected)">An Ausgewählte ({{ selected.length }})</button>
      <ConfirmButton title="An alle vergeben" text="Ausbildung an das gesamte passende Personal vergeben?" :disabled="busy || !training" @confirm="teach()">An alle</ConfirmButton>
      <ConfirmButton title="Lehrgänge beenden" :text="`Laufende Lehrgänge (${running}) sofort beenden?`" :disabled="!running" @confirm="finish">Lehrgänge sofort beenden ({{ running }})</ConfirmButton>
    </div>
    <StaffStation v-for="station in stations" :key="station.id" v-model:selected="selected" :building="station" :members="membersOf(station.id)" :editable="editable" @changed="emit('changed')" />
    <p v-if="!stations.length" class="empty">Keine Wachen mit Personal.</p>
  </div>
</template>

<style scoped>
.staff { display: grid; gap: 14px; }
.training { width: auto; }
</style>
