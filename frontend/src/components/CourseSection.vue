<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { trainingName, usefulAt } from '@/lib/staff'
import { factorOf } from '@/lib/rewards'
import type { Building, Member } from '@/lib/types'

/** Lehrgänge einer Schule. Teilnehmer können aus mehreren Wachen kommen. */
const props = defineProps<{ school: Building; members: Member[]; loaded: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const text = ref('')
const selected = ref(new Set<number>())

const offers = computed(() => {
  const key = game.buildingType.get(props.school.typeId)?.key
  return game.trainings.filter((t) => t.active && t.school === key)
})
const chosenKey = ref(offers.value[0]?.key)
const training = computed(() => offers.value.find((t) => t.key === chosenKey.value))
const full = computed(() => props.school.courses.length >= props.school.classrooms)

const stationOf = (m: Member) => game.buildings.get(m.buildingId)
const vehicleOf = (m: Member) => game.vehicles.get(m.vehicleId ?? 0)
const available = computed(() => props.members.filter((m) => {
  const vehicle = vehicleOf(m)
  return training.value && !m.course && !m.trainings.includes(training.value.key)
    && usefulAt(training.value, game.buildingType.get(stationOf(m)?.typeId ?? 0), [...game.vehicleTypes, ...game.equipmentTypes])
    && (!vehicle || vehicle.status === 2 || vehicle.status === 6)
}))
const chosen = computed(() => available.value.filter((m) => selected.value.has(m.id)))
/** Je Wache eine Gruppe, freie Kräfte zuerst. */
const groups = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const result = new Map<string, Member[]>()
  for (const m of [...available.value].sort((a, b) => Number(!!a.vehicleId) - Number(!!b.vehicleId) || a.id - b.id)) {
    const station = stationOf(m)?.name ?? ''
    if (`${m.name} ${station}`.toLowerCase().includes(needle)) result.set(station, [...(result.get(station) ?? []), m])
  }
  return [...result].sort(([a], [b]) => a.localeCompare(b, 'de', { numeric: true }))
})
const price = computed(() => (training.value?.cost ?? 0) * chosen.value.length)

function toggle(member: Member) {
  if (!selected.value.delete(member.id)) selected.value.add(member.id)
}

async function start() {
  const key = training.value?.key
  if (!key) return
  busy.value = true
  const result = await game.attempt(() => api.startCourse(props.school.id, key, chosen.value.map((m) => m.id)))
  busy.value = false
  if (result) {
    selected.value = new Set()
    game.apply({ type: 'building.updated', at: '', data: result })
  }
  emit('changed')
}
</script>

<template>
  <h3>Laufende Lehrgänge <span class="muted">{{ school.courses.length }} von {{ school.classrooms }} Lehrsälen belegt</span></h3>
  <table v-if="school.courses.length" class="table">
    <thead><tr><th>Lehrgang</th><th class="num">Teilnehmer</th><th class="num">Restzeit</th></tr></thead>
    <tbody>
      <tr v-for="course in school.courses" :key="course.id">
        <td>{{ trainingName(course.training, game.trainings) }}</td>
        <td class="num">{{ course.participants }}</td>
        <td class="num">{{ formatDuration((new Date(course.endsAt).getTime() - game.now) / 1000) }}</td>
      </tr>
    </tbody>
  </table>
  <p v-else class="empty">Gerade läuft kein Lehrgang.</p>

  <h3>Lehrgang starten</h3>
  <p v-if="full" class="text note">Alle Lehrsäle sind belegt.</p>
  <template v-else>
    <div class="bar">
      <label>Lehrgang
        <select v-model="chosenKey" class="input">
          <option v-for="t in offers" :key="t.key" :value="t.key">{{ t.name }}</option>
        </select>
      </label>
      <label>Teilnehmer suchen <input v-model="text" class="input" type="search" placeholder="Name oder Wache" /></label>
    </div>
    <p v-if="training" class="text">
      {{ training.description }}
      <span class="muted">Dauer {{ formatDuration(training.durationMinutes * 60 * game.limits.courseFactor / factorOf(game.world.rewards, 'TRAINING', game.now)) }}, {{ formatNumber(training.cost) }} Credits je Teilnehmer, höchstens {{ school.seats }} Teilnehmer.</span>
    </p>
    <div class="people">
      <fieldset v-for="[station, list] in groups" :key="station">
        <legend>{{ station }}</legend>
        <label v-for="member in list" :key="member.id" class="person">
          <input type="checkbox" :checked="selected.has(member.id)" :disabled="!selected.has(member.id) && chosen.length >= school.seats" @change="toggle(member)" />
          {{ member.name }} <span class="muted">{{ vehicleOf(member)?.callsign ?? 'frei' }}</span>
        </label>
      </fieldset>
      <p v-if="!groups.length" class="empty">{{ loaded ? 'Niemand kann gerade an diesem Lehrgang teilnehmen.' : 'Personal wird geladen …' }}</p>
    </div>
    <p class="text muted">Wer auf einem Fahrzeug eingeteilt ist, fehlt dort bis zum Ende des Lehrgangs.</p>
    <div class="bar">
      <button class="btn btn-primary" :disabled="busy || !chosen.length || chosen.length > school.seats || (game.me?.credits ?? 0) < price" @click="start">
        Lehrgang mit {{ chosen.length }} Teilnehmern starten ({{ formatNumber(price) }} Credits)
      </button>
    </div>
  </template>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.bar { display: flex; flex-wrap: wrap; gap: 10px; padding: 0 10px 10px; }
.bar label { flex: 1 1 200px; display: grid; gap: 4px; }
.text { padding: 0 10px 10px; }
.note { color: var(--fms-3); }
.people { max-height: 34vh; overflow: auto; margin: 0 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
fieldset { margin: 0; padding: 0 8px 8px; border: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 2px 10px; }
legend { padding: 8px 0 4px; font-weight: 600; color: #fff; }
.person { display: flex; align-items: center; gap: 6px; }
.person .muted { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
