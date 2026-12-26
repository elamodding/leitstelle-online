<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatMinutes, formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import { inTimeShare } from '@/lib/statistics'
import type { Statistics } from '@/lib/types'
import ResponseChart from './ResponseChart.vue'

/** Wie schnell das erste Fahrzeug da ist und wie stark die Fahrzeuge gebunden sind. */
const props = defineProps<{ data: Statistics }>()
const table = ref(false)
const share = computed(() => inTimeShare(props.data.response))
const time = (seconds?: number) => (seconds === undefined ? '–' : `${formatMinutes(seconds)} min`)
const percent = (value: number) => `${Math.round(value * 100)} %`
const measured = computed(() => props.data.perDay.some((d) => d.inTime || d.late))
</script>

<template>
  <section>
    <h3>Hilfsfrist</h3>
    <p class="hero"><strong>{{ share === undefined ? '–' : percent(share) }}</strong> der Einsätze in höchstens {{ data.response.limitMinutes }} Minuten erreicht</p>
    <dl class="tiles">
      <div><dt>Rechtzeitig</dt><dd>{{ formatNumber(data.response.inTime) }}</dd></div>
      <div><dt>Zu spät</dt><dd>{{ formatNumber(data.response.late) }}</dd></div>
      <div><dt>Nicht erreicht</dt><dd>{{ formatNumber(data.response.missed) }}</dd></div>
      <div><dt>50 % schneller als</dt><dd>{{ time(data.response.median) }}</dd></div>
      <div><dt>95 % schneller als</dt><dd>{{ time(data.response.p95) }}</dd></div>
    </dl>
    <template v-if="measured">
      <div class="legend">
        <span><i class="good" /> rechtzeitig</span><span><i class="late" /> zu spät oder nicht erreicht</span>
        <button class="btn btn-small" :aria-pressed="table" @click="table = !table">Tabelle</button>
      </div>
      <table v-if="table" class="table">
        <thead><tr><th>Tag</th><th class="num">Rechtzeitig</th><th class="num">Zu spät</th></tr></thead>
        <tbody><tr v-for="d in [...data.perDay].reverse()" :key="d.day"><td>{{ d.day.split('-').reverse().join('.') }}</td><td class="num">{{ d.inTime }}</td><td class="num">{{ d.late }}</td></tr></tbody>
      </table>
      <ResponseChart v-else :days="data.perDay" />
    </template>
    <p v-else class="muted">In diesem Zeitraum gab es noch keinen Einsatz, der zählt.</p>
    <p class="muted">Gemessen wird vom Eingang des Einsatzes bis zum ersten Fahrzeug vor Ort. Großlagen zählen nicht mit.</p>
  </section>

  <section v-if="data.calls.classified">
    <h3>Notrufe</h3>
    <p>{{ formatNumber(data.calls.correct) }} von {{ formatNumber(data.calls.classified) }} richtig eingestuft</p>
  </section>

  <section v-if="data.utilization.length">
    <h3>Auslastung der Fahrzeuge</h3>
    <div v-for="u in data.utilization" :key="u.org" class="use">
      <span>{{ ORG_NAMES[u.org] }} <span class="muted">({{ formatNumber(u.vehicles) }})</span></span>
      <span class="track" aria-hidden="true"><span :style="{ width: `${u.share * 100}%` }" /></span>
      <b>{{ percent(u.share) }}</b>
    </div>
    <p class="muted">Anteil der Zeit, in der die Fahrzeuge in Einsätzen gebunden waren.</p>
  </section>
</template>

<style scoped>
section { display: grid; gap: 10px; min-width: 0; }
h3 { font-size: 16px; }
.hero strong { margin-right: 6px; color: #fff; font-size: 34px; line-height: 1; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 8px; margin: 0; }
.tiles div { padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 17px; font-weight: 600; }
.legend { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 14px; }
.legend button { margin-left: auto; }
i { display: inline-block; width: 11px; height: 11px; border-radius: 2px; }
i.good { background: var(--in-time); }
i.late { background: var(--too-late); }
.use { display: grid; grid-template-columns: 190px 1fr 48px; align-items: center; gap: 10px; }
.use b { text-align: right; font-variant-numeric: tabular-nums; }
.track { height: 10px; border-radius: var(--radius); background: var(--surface-3); overflow: hidden; }
.track span { display: block; height: 100%; border-radius: 0 4px 4px 0; background: var(--in-time); }
@media (max-width: 520px) { .use { grid-template-columns: 120px 1fr 44px; } }
</style>
