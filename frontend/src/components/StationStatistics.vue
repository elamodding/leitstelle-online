<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { Org, StationDetail } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

/** Verdienst, gefahrene und entstandene Einsätze einer Wache. */
const PERIODS = [{ days: 1, label: '24 Stunden' }, { days: 7, label: '7 Tage' }, { days: 30, label: '30 Tage' }] as const
const props = defineProps<{ id: number }>()
const game = useGame()
const days = ref<1 | 7 | 30>(7)
const data = ref<StationDetail>()
const failed = ref(false)
let request = 0

async function load() {
  const current = ++request
  const result = await game.attempt(() => api.stationStatistics(props.id, days.value))
  if (current !== request) return
  data.value = result
  failed.value = !result
}
watch(days, load, { immediate: true })

const lists = computed(() => [
  { title: 'Gefahrene Einsätze', rows: data.value?.driven ?? [], empty: 'In diesem Zeitraum ist hier noch kein Fahrzeug an einem Einsatz angekommen.' },
  { title: 'Hier entstandene Einsätze', rows: data.value?.generated ?? [], empty: 'In diesem Zeitraum ist hier noch kein Einsatz entstanden.' },
  { title: 'Einsätze je Fahrzeug', rows: data.value?.vehicles ?? [], empty: 'Hier steht noch kein Fahrzeug.' },
])
const most = (rows: { count: number }[]) => Math.max(1, ...rows.map((r) => r.count))
const vehicles = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.id).length)
/** So viele Fahrzeuge fehlen bis zum nächsten Einsatz mehr. */
const missing = computed(() => {
  const step = game.limits.vehiclesPerExtra
  return step ? step - (vehicles.value % step) : 0
})
</script>

<template>
  <div class="stats">
    <nav aria-label="Zeitraum">
      <button v-for="p in PERIODS" :key="p.days" class="btn btn-small" :aria-pressed="days === p.days" @click="days = p.days">{{ p.label }}</button>
    </nav>
    <template v-if="data">
      <dl class="tiles">
        <div><dt>Verdiente Credits</dt><dd>{{ formatNumber(data.summary.credits) }}</dd></div>
        <div><dt>Gefahrene Einsätze</dt><dd>{{ formatNumber(data.summary.driven) }}</dd></div>
        <div><dt>Entstandene Einsätze</dt><dd>{{ formatNumber(data.summary.generated) }}</dd></div>
        <div v-if="data.summary.expired"><dt>Davon verfallen</dt><dd>{{ formatNumber(data.summary.expired) }}</dd></div>
        <div><dt>Gerade offen</dt><dd>{{ data.summary.open }} von {{ game.stationLimit(id) }}</dd></div>
      </dl>
      <p class="muted">
        Diese Wache darf {{ game.stationLimit(id) }} Einsätze zugleich haben.
        <template v-if="missing">Mit {{ missing }} {{ missing === 1 ? 'weiteren Fahrzeug' : 'weiteren Fahrzeugen' }} wird es einer mehr.</template>
      </p>
      <section v-for="list in lists" :key="list.title">
        <h3>{{ list.title }}</h3>
        <ul v-if="list.rows.length">
          <li v-for="(row, i) in list.rows" :key="i">
            <span>{{ row.name }}</span>
            <span class="track" aria-hidden="true"><span :style="{ width: `${(row.count / most(list.rows)) * 100}%` }" /></span>
            <b>{{ formatNumber(row.count) }}</b>
          </li>
        </ul>
        <p v-else class="muted">{{ list.empty }}</p>
      </section>
      <section>
        <h3>Diese Einsätze können hier entstehen <span class="muted">({{ data.possible.length }})</span></h3>
        <p v-if="data.possible.length" class="kinds"><span v-for="(kind, i) in data.possible" :key="i"><OrgIcon :org="kind.org as Org" :size="13" /> {{ kind.keyword }}</span></p>
        <p v-else class="muted">Zurzeit keine. Dafür brauchst du ein einsatzbereites Fahrzeug mit Besatzung.</p>
      </section>
      <p class="muted">Waren Fahrzeuge mehrerer Wachen beteiligt, wird der Verdienst nach Zahl der Fahrzeuge geteilt.</p>
    </template>
    <p v-else-if="failed" class="empty">Die Statistik ist gerade nicht erreichbar. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
    <p v-else class="empty">Wird geladen …</p>
  </div>
</template>

<style scoped>
.stats { display: grid; gap: 16px; padding: 14px; }
nav { display: flex; gap: 6px; }
nav [aria-pressed='true'] { background: var(--surface-3); border-color: #888; color: #fff; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: 8px; margin: 0; }
.tiles div { padding: 10px 12px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 20px; font-weight: 600; }
section { display: grid; gap: 8px; min-width: 0; }
h3 { font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); }
ul { display: grid; gap: 5px; max-height: 260px; margin: 0; padding: 0; overflow: auto; list-style: none; }
li { display: grid; grid-template-columns: minmax(0, 230px) 1fr 42px; align-items: center; gap: 10px; }
li b { text-align: right; font-variant-numeric: tabular-nums; }
.track { height: 9px; border-radius: var(--radius); background: var(--surface-3); overflow: hidden; }
.track span { display: block; height: 100%; border-radius: 0 4px 4px 0; background: #3987e5; }
.kinds { display: flex; flex-wrap: wrap; gap: 5px; max-height: 220px; overflow: auto; }
.kinds span { display: inline-flex; align-items: center; gap: 5px; padding: 3px 8px; background: var(--surface-2); border-radius: var(--radius); font-size: 13px; }
@media (max-width: 520px) { li { grid-template-columns: minmax(0, 1fr) 70px 34px; } }
</style>
