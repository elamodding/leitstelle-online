<script setup lang="ts">
import { computed, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import PageProblem from '@/site/PageProblem.vue'
import EntryRow from './EntryRow.vue'
import type { Hits } from './types'
import { title, useLoad, wikiGet } from './wiki'

const props = defineProps<{ q: string }>()
const { data, problem, reload } = useLoad(() => props.q, () => wikiGet<Hits[]>(`/suche?q=${encodeURIComponent(props.q)}`))
const total = computed(() => data.value?.reduce((sum, h) => sum + h.total, 0) ?? 0)
watch(() => props.q, (q) => title(q ? `Suche: ${q}` : 'Suche'), { immediate: true })
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data">
    <h1>{{ total ? `${formatNumber(total)} Treffer für „${q}“` : `Nichts gefunden für „${q}“` }}</h1>
    <p v-if="!total" class="muted">Versuch es mit einem kürzeren Wort oder einer Abkürzung, zum Beispiel „HLF“ oder „Drehleiter“.</p>
    <section v-for="h in data" :key="h.section">
      <h2>{{ h.title }}</h2>
      <table class="table"><tbody><EntryRow v-for="e in h.entries" :key="e.path" :entry="e" :columns="[]" /></tbody></table>
      <a v-if="h.total > h.entries.length" class="link" :href="`/${h.section}?q=${encodeURIComponent(q)}`">Alle {{ formatNumber(h.total) }} zeigen</a>
    </section>
  </template>
</template>

<style scoped>
h1 { font-size: 28px; }
h2 { margin: 22px 0 4px; font-size: 21px; }
.table { width: 100%; margin-bottom: 6px; }
</style>
