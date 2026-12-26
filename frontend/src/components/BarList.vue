<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber } from '@/lib/format'

/** Rangfolge mit Balken, die längste Zeile füllt die Breite. */
const props = defineProps<{ title: string; rows: { name: string; count: number }[]; empty: string }>()
const most = computed(() => Math.max(1, ...props.rows.map((r) => r.count)))
</script>

<template>
  <section>
    <h3>{{ title }}</h3>
    <ul v-if="rows.length">
      <li v-for="(row, i) in rows" :key="i">
        <span>{{ row.name }}</span>
        <span class="track" aria-hidden="true"><span :style="{ width: `${(row.count / most) * 100}%` }" /></span>
        <b>{{ formatNumber(row.count) }}</b>
      </li>
    </ul>
    <p v-else class="muted">{{ empty }}</p>
  </section>
</template>

<style scoped>
section { display: grid; gap: 8px; align-content: start; min-width: 0; }
h3 { font-size: 16px; }
ul { display: grid; gap: 7px; margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 3px 10px; }
li > span:first-child { overflow-wrap: anywhere; }
b { color: #fff; font-variant-numeric: tabular-nums; }
.track { grid-area: 2 / 1 / 3 / 3; height: 6px; border-radius: var(--radius); background: var(--surface-3); overflow: hidden; }
.track span { display: block; height: 100%; border-radius: 0 4px 4px 0; background: #b3aea4; }
</style>
