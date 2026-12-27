<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { lastDays } from '@/lib/clinic'
import { formatMoment, formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import type { Building, CenterReport, DispatchEntry, Org } from '@/lib/types'
import BarChart from './BarChart.vue'
import BarList from './BarList.vue'

/** Was eine Leitstelle in zwei Wochen übernommen hat und die letzten Einsätze. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const reports = ref<CenterReport[]>()
const entries = ref<DispatchEntry[]>()
async function load() {
  const [r, e] = await Promise.all([game.attempt(() => api.centers()), game.attempt(() => api.dispatched())])
  reports.value = r ?? reports.value ?? []
  entries.value = e ?? entries.value ?? []
}
onMounted(load)
// Übernimmt gerade jemand einen Einsatz, steht er gleich in der Liste.
watch(() => props.building.control!.dispatchers.reduce((sum, d) => sum + d.experience, 0), load)
const report = computed(() => reports.value?.find((r) => r.id === props.building.id))
const sum = (key: 'missions' | 'credits') => report.value?.days.reduce((s, d) => s + d[key], 0) ?? 0
const bars = (key: 'missions' | 'credits') => lastDays({ days: report.value?.days ?? [] }, game.now, (d) => d[key])
const orgs = computed(() => Object.entries(report.value?.orgs ?? {}).map(([o, count]) => ({ name: ORG_NAMES[o as Org], count: count! })).sort((a, b) => b.count - a.count))
const own = computed(() => (entries.value ?? []).filter((e) => !e.centerId || e.centerId === props.building.id))
const STATES: Record<string, string> = { OPEN: 'läuft', DONE: 'erledigt', EXPIRED: 'verfallen' }
</script>

<template>
  <div v-if="reports" class="statistics">
    <p>In den letzten 14 Tagen: <strong>{{ formatNumber(sum('missions')) }} Einsätze</strong> und <strong>{{ formatNumber(sum('credits')) }} Credits</strong>.</p>
    <div v-if="sum('missions')" class="charts">
      <BarChart title="Übernommene Einsätze" unit="Einsätze" :bars="bars('missions')" />
      <BarChart title="Verdient" unit="Credits" :bars="bars('credits')" />
      <BarList title="Nach Organisation" :rows="orgs" empty="Noch keine Einsätze." />
    </div>
    <h3>Zuletzt automatisch disponiert</h3>
    <table v-if="own.length" class="table cards">
      <thead><tr><th>Einsatz</th><th>Disponent</th><th>Alarmiert</th><th>Stand</th><th class="num">Credits</th></tr></thead>
      <tbody>
        <tr v-for="e in own" :key="e.missionId">
          <td>{{ e.keyword }}<small class="muted">{{ e.address }}</small></td>
          <td data-label="Disponent">{{ e.dispatcher }}</td>
          <td data-label="Alarmiert">{{ formatMoment(e.at, game.now) }}</td>
          <td data-label="Stand">{{ STATES[e.state] ?? 'beendet' }}</td>
          <td class="num" data-label="Credits">{{ formatNumber(e.credits) }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else class="muted">Noch keine Einsätze. Sobald jemand ausgebildet ist, geht es nach deinen Regeln los.</p>
  </div>
</template>

<style scoped>
.statistics { display: grid; gap: 12px; }
.charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 360px), 1fr)); gap: 16px; }
h3 { font-size: 15px; }
td small { display: block; }
</style>
