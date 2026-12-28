<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber } from '@/lib/format'
import type { Info, Listing } from './types'
import { useLoad, wikiGet } from './wiki'

const props = defineProps<{ info: Info }>()
const { data } = useLoad(() => 0, () => wikiGet<Listing>('/anleitungen'))
const parts = computed(() => props.info.sections.filter((s) => s.key !== 'anleitungen'))
const groups = computed(() => data.value?.groups.map((g) => ({ ...g, list: data.value!.entries.filter((e) => e.group === g.key) })) ?? [])
</script>

<template>
  <h1>Leitstelle-Live Wiki</h1>
  <p class="intro">Alle Fahrzeuge, Gebäude, Lehrgänge und Einsätze mit Preisen, Bedarf und Verweisen. Die Angaben kommen direkt aus dem Spiel und ändern sich mit ihm.</p>
  <ul class="parts">
    <li v-for="s in parts" :key="s.key"><a class="sheet" :href="`/${s.key}`"><b>{{ s.title }}</b><span class="count">{{ formatNumber(s.entries) }}</span><small class="muted">{{ s.about }}</small></a></li>
  </ul>
  <h2>Anleitungen</h2>
  <div class="guides">
    <section v-for="g in groups" :key="g.key"><h3>{{ g.label }}</h3><ul><li v-for="e in g.list" :key="e.path"><a class="plain" :href="e.path">{{ e.title }}</a></li></ul></section>
  </div>
</template>

<style scoped>
h1 { font-size: 34px; }
h2 { margin: 30px 0 12px; font-size: 24px; }
h3 { margin-bottom: 6px; padding-bottom: 5px; border-bottom: 1px solid var(--line); font-size: 18px; }
ul { margin: 0; padding: 0; list-style: none; }
.intro { max-width: 680px; margin: 8px 0 20px; }
.parts { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 10px; }
.parts a { display: grid; grid-template-columns: 1fr auto; gap: 4px 12px; height: 100%; padding: 14px 16px; align-content: start; color: inherit; text-decoration: none; }
.parts a:hover { border-color: var(--brand-red); }
.parts b { font: 700 21px/1.1 var(--font-head); }
.count { color: var(--text-muted); font: 700 21px/1.1 var(--font-head); font-variant-numeric: tabular-nums; }
.parts small { grid-column: 1 / -1; font-size: 14px; }
.guides { columns: 3 280px; column-gap: 28px; }
.guides section { break-inside: avoid; margin-bottom: 22px; }
.guides li { padding: 4px 0; }
</style>
