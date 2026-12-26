<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber } from '@/lib/format'
import { change, dayName, shortDay } from '@/lib/statistics'
import type { Activity } from '@/lib/types'
import BarChart from './BarChart.vue'

/** Einsätze und Verdienst im Zeitraum, verglichen mit dem davor, und die Bilanz seit der Registrierung. */
const props = defineProps<{ data: Activity; days: number }>()
const tiles = computed(() => [
  { label: 'Abgeschlossene Einsätze', value: props.data.now.finished, before: props.data.before.finished },
  { label: 'Verdiente Credits', value: props.data.now.credits, before: props.data.before.credits },
  { label: 'Verfallene Einsätze', value: props.data.now.expired, before: props.data.before.expired },
])
const previous = computed(() => (props.days === 1 ? 'den 24 Stunden davor' : `den ${props.days} Tagen davor`))
const missions = computed(() => props.data.perDay.map((d) => ({ label: shortDay(d.day), name: dayName(d.day), value: d.missions })))
const credits = computed(() => props.data.perDay.map((d) => ({ label: shortDay(d.day), name: dayName(d.day), value: d.credits })))
const career = computed(() => props.data.career)
const NAMES = { mission: 'Einsätze', person: 'Transporte', reward: 'Boni und Events', build: 'Gebäude, Fahrzeuge und Ausrüstung', staff: 'Personal und Lehrgänge', other: 'Sonstiges' }
</script>

<template>
  <section>
    <dl class="tiles big">
      <div v-for="t in tiles" :key="t.label"><dt>{{ t.label }}</dt><dd>{{ formatNumber(t.value) }}</dd><small class="muted">{{ change(t.value, t.before) }}</small></div>
    </dl>
    <p class="muted">Verglichen mit {{ previous }}.</p>
  </section>
  <template v-if="days > 1">
    <BarChart title="Einsätze je Tag" unit="Einsätze" :bars="missions" />
    <BarChart title="Verdienst je Tag" unit="Credits" :bars="credits" />
  </template>
  <section v-if="data.money.length">
    <h3>Credits</h3>
    <table class="table">
      <thead><tr><th>Woher und wofür</th><th class="num">Eingenommen</th><th class="num">Ausgegeben</th></tr></thead>
      <tbody><tr v-for="m in data.money" :key="m.source"><td>{{ NAMES[m.source] }}</td><td class="num">{{ formatNumber(m.income) }}</td><td class="num">{{ formatNumber(m.expense) }}</td></tr></tbody>
    </table>
  </section>
  <section>
    <h3>Seit deiner Registrierung am {{ dayName(career.since) }}</h3>
    <dl class="tiles">
      <div><dt>Abgeschlossene Einsätze</dt><dd>{{ formatNumber(career.totals.finished) }}</dd></div>
      <div><dt>Verdiente Credits</dt><dd>{{ formatNumber(career.totals.credits) }}</dd></div>
      <div v-if="career.bestDay"><dt>Bester Tag, {{ dayName(career.bestDay.day) }}</dt><dd>{{ formatNumber(career.bestDay.missions) }} {{ career.bestDay.missions === 1 ? 'Einsatz' : 'Einsätze' }}</dd></div>
      <div v-if="career.longestStreak"><dt>Längste Serie</dt><dd>{{ career.longestStreak }} {{ career.longestStreak === 1 ? 'Tag' : 'Tage' }}</dd></div>
      <div><dt>Gebäude</dt><dd>{{ formatNumber(career.buildings) }}</dd></div>
      <div><dt>Fahrzeuge</dt><dd>{{ formatNumber(career.vehicles) }}</dd></div>
      <div><dt>Personal</dt><dd>{{ formatNumber(career.personnel) }}</dd></div>
    </dl>
    <p class="muted">Eine Serie zählt Tage hintereinander mit mindestens einem abgeschlossenen Einsatz.</p>
  </section>
</template>

<style scoped>
section { display: grid; gap: 10px; min-width: 0; }
h3 { font-size: 16px; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 8px; margin: 0; }
.tiles div { padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 17px; font-weight: 600; }
.big div { padding: 12px 14px; }
.big dd { font-size: 28px; line-height: 1.1; }
</style>
