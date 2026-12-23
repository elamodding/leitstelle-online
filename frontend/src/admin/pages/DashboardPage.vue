<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDate, formatClock, formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import HeatMap from '../charts/HeatMap.vue'
import TimeChart from '../charts/TimeChart.vue'
import { useAdmin } from '../store'
import type { DashboardData } from '../types'

const REFRESH_MS = 10_000
const DAY = 86_400_000

const admin = useAdmin()
const data = ref<DashboardData>()
const days = ref<1 | 7>(1)
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  data.value = await admin.attempt(adminApi.dashboard) ?? data.value
}
onMounted(() => {
  void load()
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))

const recent = <T extends { at: string }>(list: T[] = []) => {
  const since = Date.now() - days.value * DAY
  return list.filter((item) => Date.parse(item.at) >= since)
}
const online = computed(() => recent(data.value?.samples).map((s) => ({ at: s.at, value: s.online })))
const credits = computed(() => recent(data.value?.samples).map((s) => ({ at: s.at, value: s.creditsTotal })))
const missions = computed(() => recent(data.value?.missionsPerHour).map((h) => ({ at: h.at, value: h.missions })))

const tiles = computed(() => {
  const t = data.value?.tiles
  return t ? [
    { label: 'Spieler online', value: t.online, note: `von ${formatNumber(t.players)}` },
    { label: 'Registrierungen heute', value: t.registeredToday, note: `${formatNumber(t.registeredWeek)} in 7 Tagen` },
    { label: 'Offene Einsätze', value: t.openMissions },
    { label: 'Alarmierungen je Minute', value: t.alarmsPerMinute },
    { label: 'Verbünde', value: t.alliances },
    { label: 'Offene Meldungen', value: t.openReports },
    { label: 'Offene Tickets', value: t.openTickets },
    { label: 'Credits im Umlauf', value: t.creditsTotal },
  ] : []
})
const percent = (share: number) => `${Math.round(share * 100)} %`
const gigabytes = (bytes: number) => `${(bytes / 2 ** 30).toLocaleString('de-DE', { maximumFractionDigits: 1 })} GB`
const system = computed(() => {
  const s = data.value?.system
  return s ? [
    ['Version', s.version],
    ['Läuft seit', `${formatDate(s.startedAt)}, ${formatClock(s.startedAt)} Uhr`],
    ['Prozessor', percent(Math.max(0, s.cpu))],
    ['Arbeitsspeicher', `${gigabytes(s.memoryUsed)} von ${gigabytes(s.memoryTotal)}`],
    ['Speicher der Anwendung', `${gigabytes(s.heapUsed)} von ${gigabytes(s.heapMax)}`],
    ['Datenbankverbindungen', `${s.dbActive} von ${s.dbMax}`],
    ['Live-Verbindungen', formatNumber(s.webSockets)],
    ['Überfällige Aufgaben', formatNumber(s.jobsOverdue)],
    ['Antwortzeit Routing', s.routingMs === undefined ? 'keine Antwort' : `${formatNumber(Math.round(s.routingMs))} ms`],
    ['Fehlerrate', s.requests ? `${percent(s.errors / s.requests)} (${formatNumber(s.errors)} von ${formatNumber(s.requests)} Anfragen)` : 'keine Anfragen'],
  ] : []
})
</script>

<template>
  <section class="page">
    <div class="page-head">
      <h1>Dashboard</h1>
      <div class="actions" role="group" aria-label="Zeitraum der Diagramme">
        <button class="btn btn-small" :aria-pressed="days === 1" @click="days = 1">24 Stunden</button>
        <button class="btn btn-small" :aria-pressed="days === 7" @click="days = 7">7 Tage</button>
      </div>
    </div>
    <template v-if="data">
      <div class="tiles">
        <div v-for="tile in tiles" :key="tile.label" class="box tile">
          <span class="muted">{{ tile.label }}</span><strong>{{ formatNumber(tile.value) }}</strong><small class="muted">{{ tile.note }}</small>
        </div>
      </div>
      <div class="charts">
        <TimeChart title="Spieler online" unit="Spieler" kind="line" zero :data="online" />
        <TimeChart title="Neue Einsätze je Stunde" unit="Einsätze" :kind="days === 1 ? 'bars' : 'line'" zero :data="missions" />
        <TimeChart title="Credits im Umlauf" unit="Credits" kind="line" :data="credits" />
        <div class="box">
          <h2>Systemzustand</h2>
          <dl class="facts"><template v-for="[label, value] in system" :key="label"><dt>{{ label }}</dt><dd>{{ value }}</dd></template></dl>
        </div>
      </div>
      <div class="box">
        <h2>Offene Einsätze in Deutschland</h2>
        <HeatMap :points="data.heat" />
      </div>
    </template>
  </section>
</template>

<style scoped>
.tiles { display: grid; gap: 10px; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); }
.charts { display: grid; gap: 14px; grid-template-columns: repeat(auto-fit, minmax(min(460px, 100%), 1fr)); }
.tile { gap: 2px; }
.tile strong { color: #fff; font-size: 24px; font-weight: 600; }
</style>
