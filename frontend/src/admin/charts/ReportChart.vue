<script setup lang="ts">
import { ref } from 'vue'
import { chartCsv, download, formatUnit, type Chart } from '../insights'
import GridChart from './GridChart.vue'
import RankChart from './RankChart.vue'
import SeriesChart from './SeriesChart.vue'

/** Ein Diagramm mit Titel, dazu dieselben Zahlen als Tabelle und als Datei. */
defineProps<{ chart: Chart }>()
const table = ref(false)
</script>

<template>
  <figure class="box" :class="{ wide: chart.kind === 'GRID' }">
    <figcaption>
      <div class="actions">
        <h2>{{ chart.title }}</h2>
        <button type="button" class="btn btn-small" :aria-pressed="table" @click="table = !table">Tabelle</button>
        <button type="button" class="btn btn-small" :aria-label="`${chart.title} als CSV-Datei speichern`" @click="download(chart.title, chartCsv(chart))">CSV</button>
      </div>
      <p v-if="chart.hint" class="muted">{{ chart.hint }}</p>
    </figcaption>
    <div v-if="table" class="table-view">
      <table class="table">
        <template v-if="chart.kind === 'GRID'">
          <thead><tr><th>Uhr</th><th v-for="s in chart.series" :key="s.name" class="num">{{ s.name }}</th></tr></thead>
          <tbody><tr v-for="(hour, i) in chart.labels" :key="hour"><td>{{ hour }}</td><td v-for="s in chart.series" :key="s.name" class="num">{{ formatUnit(s.values[i], chart.unit) }}</td></tr></tbody>
        </template>
        <template v-else>
          <thead><tr><th /><th v-for="s in chart.series" :key="s.name" class="num">{{ s.name }}</th></tr></thead>
          <tbody><tr v-for="(label, i) in chart.labels" :key="i"><td>{{ chart.names[i] ?? label }}</td><td v-for="s in chart.series" :key="s.name" class="num">{{ formatUnit(s.values[i], chart.unit) }}</td></tr></tbody>
        </template>
      </table>
    </div>
    <GridChart v-else-if="chart.kind === 'GRID'" :chart="chart" />
    <RankChart v-else-if="chart.kind === 'RANK'" :chart="chart" />
    <SeriesChart v-else :chart="chart" />
  </figure>
</template>

<style scoped>
figure { margin: 0; }
h2 { margin-right: auto; }
figcaption p { margin: 2px 0 0; font-size: 13px; }
.table-view { max-height: 300px; overflow: auto; }
</style>
