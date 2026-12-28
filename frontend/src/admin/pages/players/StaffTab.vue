<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import MoreButton from '../../components/MoreButton.vue'
import { fits, usePart } from '../../lists'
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
const search = ref('')
const trainingName = computed(() => new Map(trainings.value.map((t) => [t.key, t.name])))
/** Je Wache die Personen, auf die die Suche passt. Passt sie auf den Namen der Wache, alle. */
const found = computed(() => {
  const members = new Map<number, PlayerDetail['personnel']>()
  props.detail.personnel.forEach((m) => members.set(m.buildingId, [...(members.get(m.buildingId) ?? []), m]))
  return stations.value.flatMap((building) => {
    const all = members.get(building.id) ?? []
    const list = !search.value.trim() || fits(search.value, building.name) ? all : all.filter((m) => fits(search.value, m.name, ...m.trainings.map((t) => trainingName.value.get(t))))
    return list.length || !search.value.trim() || fits(search.value, building.name) ? [{ building, members: list }] : []
  })
})
const { part, rest, step, more } = usePart(() => found.value, 10, () => search.value)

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
    <input v-if="detail.personnel.length" v-model="search" class="input find" type="search" placeholder="Name, Ausbildung oder Wache" aria-label="Personal suchen" />
    <div v-if="editable" class="actions">
      <select v-model="training" class="input training" aria-label="Ausbildung">
        <option value="" disabled>Ausbildung wählen</option>
        <option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
      </select>
      <button type="button" class="btn" :disabled="busy || !training || !selected.length" @click="teach(selected)">An Ausgewählte ({{ selected.length }})</button>
      <ConfirmButton title="An alle vergeben" text="Ausbildung an das gesamte passende Personal vergeben?" :disabled="busy || !training" @confirm="teach()">An alle</ConfirmButton>
      <ConfirmButton title="Lehrgänge beenden" :text="`Laufende Lehrgänge (${running}) sofort beenden?`" :disabled="!running" @confirm="finish">Lehrgänge sofort beenden ({{ running }})</ConfirmButton>
    </div>
    <StaffStation v-for="station in part" :key="station.building.id" v-model:selected="selected" :building="station.building" :members="station.members" :editable="editable" @changed="emit('changed')" />
    <MoreButton :rest="rest" :step="step" @more="more" />
    <p v-if="stations.length && !found.length" class="empty">Niemand passt zur Suche.</p>
    <EmptyNote v-if="!stations.length" icon="people" title="Keine Wachen mit Personal" />
  </div>
</template>

<style scoped>
.staff { display: grid; gap: 14px; }
.find { max-width: 300px; }
.training { width: auto; }
</style>
