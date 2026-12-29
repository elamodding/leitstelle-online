<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { formatClock } from '@/lib/format'
import { readStored, store } from '../remember'
import { adminApi } from '../api'
import ReportChart from '../charts/ReportChart.vue'
import FigureTile from '../components/FigureTile.vue'
import PageTitle from '../components/PageTitle.vue'
import ReportTable from '../components/ReportTable.vue'
import { evenColumns } from '../lists'
import type { InsightChoices, Report } from '../insights'
import { useAdmin } from '../store'

/** Alle Zahlen des Spiels, nach Themen. Thema und Zeitraum stehen in der Adresse: `/admin/statistik/players/30`. */
const LABEL: Record<number, string> = { 1: '24 Stunden', 7: '7 Tage', 30: '30 Tage', 90: '90 Tage', 365: '1 Jahr', 730: '2 Jahre' }
const admin = useAdmin()
const choices = ref<InsightChoices>()
const report = ref<Report>()
const busy = ref(false)
const failed = ref(false)
let latest = 0
onBeforeUnmount(() => latest++)

const topic = computed(() => choices.value?.topics.find((t) => t.key === admin.id?.split('/')[0])?.key ?? choices.value?.topics[0]?.key)
const days = computed(() => {
  const wanted = Number(admin.id?.split('/')[1] ?? readStored('admin.days', '30'))
  return choices.value?.days.includes(wanted) ? wanted : 30
})
const open = (key: string, range: number) => admin.go('statistik', `${key}/${range}`)
watch(days, (value) => store('admin.days', String(value)))

async function load(fresh = false) {
  if (!topic.value) return
  const wanted = ++latest
  busy.value = true
  failed.value = false
  const [key, range] = [topic.value, days.value]
  // Eine leere Antwort heißt, dass der Server noch rechnet.
  const result = await admin.attempt(async () => {
    let found = await adminApi.insight(key, range, fresh)
    while (!found && wanted === latest) found = await adminApi.insight(key, range, false)
    return found
  })
  if (wanted !== latest) return
  busy.value = false
  failed.value = !result
  if (result) report.value = result
}
onMounted(async () => {
  choices.value = await admin.attempt(adminApi.insights)
})
watch(topic, () => (report.value = undefined))
watch([topic, days], () => load())
</script>

<template>
  <section class="page">
    <div class="page-head">
      <PageTitle />
      <span v-if="report" class="muted" role="status">{{ busy ? 'Wird berechnet …' : `Stand ${formatClock(report.at)} Uhr` }}</span>
      <button type="button" class="btn btn-small" :disabled="busy" @click="load(true)">Neu berechnen</button>
    </div>
    <template v-if="choices">
      <nav class="tabbar" aria-label="Themen">
        <button v-for="t in choices.topics" :key="t.key" type="button" :aria-pressed="topic === t.key" @click="open(t.key, days)">{{ t.label }}</button>
      </nav>
      <div class="actions" role="group" aria-label="Zeitraum">
        <button v-for="range in choices.days" :key="range" type="button" class="btn btn-small" :aria-pressed="days === range" @click="open(topic!, range)">{{ LABEL[range] ?? `${range} Tage` }}</button>
        <span class="muted">Verglichen wird mit dem gleich langen Zeitraum davor.</span>
      </div>
      <p v-if="topic === 'devices'" class="muted">Gezählt werden nur Spieler, die zugestimmt haben. Das Spiel fragt sie erst, wenn die Datenschutzerklärung unter „Impressum und Datenschutz“ veröffentlicht ist.</p>
      <p v-if="!report" class="empty">{{ failed ? 'Die Zahlen ließen sich nicht berechnen. Mit „Neu berechnen“ versuchst du es noch einmal.' : 'Wird berechnet …' }}</p>
      <div v-else class="report" :class="{ busy }">
        <div class="tiles" :style="{ '--cols': evenColumns(report.figures.length, 7) }"><FigureTile v-for="figure in report.figures" :key="figure.label" :figure="figure" /></div>
        <div class="charts"><ReportChart v-for="chart in report.charts" :key="`${topic}-${chart.title}`" :chart="chart" /></div>
        <ReportTable v-for="table in report.tables" :key="`${topic}-${table.title}`" :table="table" />
      </div>
    </template>
  </section>
</template>

<style scoped>
.report { display: grid; gap: 14px; transition: opacity 0.15s; }
.busy { opacity: 0.55; }
.tiles { display: grid; gap: 10px; grid-template-columns: repeat(auto-fill, minmax(max(min(165px, 47%), (100% - 10px * (var(--cols) - 1)) / var(--cols)), 1fr)); }
.charts { display: grid; gap: 14px; grid-template-columns: repeat(auto-fit, minmax(min(440px, 100%), 1fr)); }
</style>
