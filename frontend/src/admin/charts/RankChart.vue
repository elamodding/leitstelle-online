<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatUnit, type Chart } from '../insights'

/** Rangfolge als waagerechte Balken. Lange Listen klappen auf. */
const props = defineProps<{ chart: Chart }>()
const FIRST = 12
const all = ref(false)
const values = computed(() => props.chart.series[0]?.values ?? [])
const top = computed(() => Math.max(1e-9, ...values.value.map((v) => v ?? 0)))
const sum = computed(() => values.value.reduce<number>((a, v) => a + (v ?? 0), 0))
const share = (value: number | null) => (sum.value && value ? `${Math.round((value / sum.value) * 100)} % der Summe` : '')
const rows = computed(() => props.chart.labels.map((label, i) => ({ label, value: values.value[i] ?? null })).slice(0, all.value ? undefined : FIRST))
</script>

<template>
  <p v-if="!chart.labels.length" class="empty">In diesem Zeitraum gibt es nichts zu zeigen.</p>
  <template v-else>
    <ol>
      <li v-for="row in rows" :key="row.label" :title="share(row.value)">
        <span class="name">{{ row.label }}</span>
        <span class="track"><span class="bar" :style="{ width: `${Math.max(0, ((row.value ?? 0) / top) * 100)}%` }" /></span>
        <span class="num">{{ formatUnit(row.value, chart.unit) }}</span>
      </li>
    </ol>
    <button v-if="chart.labels.length > FIRST" type="button" class="btn btn-small" @click="all = !all">{{ all ? 'Weniger zeigen' : `Alle ${chart.labels.length} zeigen` }}</button>
  </template>
</template>

<style scoped>
ol { display: grid; gap: 5px; margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: minmax(90px, 38%) minmax(0, 1fr) auto; align-items: center; gap: 10px; }
.name { overflow-wrap: anywhere; line-height: 1.2; }
.track { height: 14px; }
.bar { display: block; height: 100%; min-width: 1px; background: #b3aea4; border-radius: 0 4px 4px 0; }
li:hover .bar { background: #e4e0d8; }
.num { min-width: 52px; text-align: right; font-variant-numeric: tabular-nums; }
button { justify-self: start; }
</style>
