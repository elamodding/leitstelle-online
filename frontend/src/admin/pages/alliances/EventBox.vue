<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { formatDateTime, formatKm, formatNumber } from '@/lib/format'
import type { AllianceEvents } from '@/lib/types'
import { adminApi } from '../../api'
import AdminMap from '../../components/AdminMap.vue'
import { useAdmin } from '../../store'
import type { AllianceDetail, Position } from '../../types'

/** Verbandsevents im Auftrag des Teams: kostenlos und ohne Wartezeit. */
const props = defineProps<{ alliance: AllianceDetail }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const data = ref<AllianceEvents>()
const point = ref<Position>()
const plan = reactive({ name: '', minutes: 60, radius: 10 })

async function load() {
  const found = await admin.attempt(() => adminApi.allianceEvents(props.alliance.id))
  if (found) data.value = found
}
onMounted(load)

async function start() {
  if (!point.value) return
  const { lat, lon } = point.value
  if (!await admin.run('Event gestartet.', () => adminApi.startAllianceEvent(props.alliance.id, { name: plan.name.trim(), minutes: plan.minutes, radius: Math.round(plan.radius * 1000), lat, lon }))) return
  plan.name = ''
  await load()
  emit('changed')
}
async function stop() {
  if (!confirm('Das laufende Event beenden? Schon entstandene Einsätze bleiben noch eine Weile offen.')) return
  if (!await admin.run('Event beendet.', () => adminApi.stopAllianceEvent(props.alliance.id))) return
  await load()
  emit('changed')
}
</script>

<template>
  <div class="box">
    <h2>Verbandsevents</h2>
    <div v-if="data?.running" class="actions">
      <p>
        <strong>{{ data.running.event.name }}</strong> läuft bis {{ formatDateTime(data.running.event.endsAt) }}, Umkreis {{ formatKm(data.running.event.radius) }},
        gestartet von {{ data.running.event.starter ?? '–' }}{{ data.running.event.byTeam ? ' (Team)' : '' }}.
        {{ data.running.counts.missions }} Einsätze, {{ data.running.counts.open }} offen, {{ data.running.counts.done }} geschafft.
      </p>
      <button v-if="admin.can('ALLIANCES_EDIT')" type="button" class="btn" @click="stop">Event beenden</button>
      <button type="button" class="btn" @click="load">Aktualisieren</button>
    </div>
    <form v-else-if="data && admin.can('ALLIANCES_EDIT')" class="fields" @submit.prevent="start">
      <label class="field full">Name <input v-model="plan.name" class="input" required maxlength="60" /></label>
      <label class="field">Dauer in Minuten <input v-model.number="plan.minutes" class="input" type="number" min="10" step="1" required /></label>
      <label class="field">Umkreis in km <input v-model.number="plan.radius" class="input" type="number" min="1" step="0.5" required /></label>
      <div class="full"><AdminMap v-model="point" :marks="alliance.buildings" /></div>
      <p class="full muted">Für den Verbund kostenlos und ohne Wartezeit. Höchstdauer, größter Umkreis, Abstand der Einsätze, Kosten und Aufschlag stehen unter „System“ und „Wirtschaft“.</p>
      <div class="actions full"><button class="btn btn-primary" :disabled="!point || !plan.name.trim()">Event starten</button></div>
    </form>
    <div v-if="data?.past.length" class="scroll">
      <table class="table">
        <thead><tr><th>Beginn</th><th>Name</th><th>Gestartet von</th><th class="num">Einsätze</th><th class="num">Geschafft</th><th class="num">Vergütung</th><th class="num">Kosten</th></tr></thead>
        <tbody>
          <tr v-for="entry in data.past" :key="entry.event.id">
            <td>{{ formatDateTime(entry.event.startedAt) }}</td>
            <td>{{ entry.event.name }}</td>
            <td>{{ entry.event.starter ?? '–' }}{{ entry.event.byTeam ? ' (Team)' : '' }}</td>
            <td class="num">{{ entry.counts.missions }}</td>
            <td class="num">{{ entry.counts.done }}</td>
            <td class="num">{{ formatNumber(entry.counts.credits) }}</td>
            <td class="num">{{ formatNumber(entry.event.cost) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else-if="data" class="empty">Noch kein Event.</p>
  </div>
</template>
