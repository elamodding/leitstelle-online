<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatMinutes, formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import { inTimeShare } from '@/lib/statistics'
import type { Statistics } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import RankMark from './RankMark.vue'
import ResponseChart from './ResponseChart.vue'

const PERIODS = [{ days: 1, label: '24 Stunden' }, { days: 7, label: '7 Tage' }, { days: 30, label: '30 Tage' }] as const

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const days = ref<1 | 7 | 30>(7)
const data = ref<Statistics>()
const failed = ref(false)
const table = ref(false)
let request = 0

async function load() {
  const current = ++request
  const result = await game.attempt(() => api.statistics(days.value))
  if (current !== request) return
  data.value = result
  failed.value = !result
}
watch(days, load, { immediate: true })

const share = computed(() => data.value && inTimeShare(data.value.response))
const time = (seconds?: number) => (seconds === undefined ? '–' : `${formatMinutes(seconds)} min`)
const percent = (value: number) => `${Math.round(value * 100)} %`
const measured = computed(() => data.value?.perDay.some((d) => d.inTime || d.late))
/** Der eigene Platz steht unter der Liste, wenn er nicht darin vorkommt. */
const ownBelow = computed(() => {
  const own = data.value?.own
  return own && !data.value?.ranking.some((r) => r.userId === own.userId) ? own : undefined
})
</script>

<template>
  <BaseDialog title="Statistik" @close="emit('close')">
    <nav aria-label="Zeitraum">
      <button v-for="p in PERIODS" :key="p.days" :aria-pressed="days === p.days" @click="days = p.days">{{ p.label }}</button>
    </nav>
    <div v-if="data" class="body">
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

      <section>
        <h3>Einsätze</h3>
        <dl class="tiles">
          <div><dt>Abgeschlossen</dt><dd>{{ formatNumber(data.finished) }}</dd></div>
          <div><dt>Verfallen</dt><dd>{{ formatNumber(data.expired) }}</dd></div>
          <div><dt>Verdiente Credits</dt><dd>{{ formatNumber(data.credits) }}</dd></div>
          <div v-if="data.calls.classified"><dt>Notrufe richtig eingestuft</dt><dd>{{ formatNumber(data.calls.correct) }} von {{ formatNumber(data.calls.classified) }}</dd></div>
        </dl>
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

      <section>
        <h3>Rangliste</h3>
        <table v-if="data.ranking.length" class="table">
          <thead><tr><th class="num">Platz</th><th>Spieler</th><th class="num">Einsätze</th></tr></thead>
          <tbody>
            <tr v-for="r in data.ranking" :key="r.userId" :class="{ own: r.userId === game.me?.id }"><td class="num">{{ r.rank }}</td><td>{{ r.name }} <RankMark :points="r.points" :staff="r.staff" named /></td><td class="num">{{ formatNumber(r.missions) }}</td></tr>
            <tr v-if="ownBelow" class="own"><td class="num">{{ ownBelow.rank }}</td><td>{{ ownBelow.name }} <RankMark :points="ownBelow.points" :staff="ownBelow.staff" named /></td><td class="num">{{ formatNumber(ownBelow.missions) }}</td></tr>
          </tbody>
        </table>
        <p v-else class="muted">Noch hat niemand einen Einsatz abgeschlossen.</p>
      </section>
    </div>
    <p v-else-if="failed" class="empty">Die Statistik ist gerade nicht erreichbar. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
    <p v-else class="empty">Wird geladen …</p>
  </BaseDialog>
</template>

<style scoped>
nav { display: flex; border-bottom: 1px solid var(--line); }
nav button { padding: 10px 14px; background: none; border: 0; border-bottom: 3px solid transparent; }
nav button[aria-pressed='true'] { border-color: var(--brand-red); color: #fff; font-weight: 600; }
.body { --in-time: #3987e5; --too-late: #d95926; display: grid; gap: 22px; padding: 14px; }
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
.own td { color: #fff; font-weight: 600; background: var(--surface-3); }
@media (max-width: 520px) { .use { grid-template-columns: 120px 1fr 44px; } }
</style>
