<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import PageLinks from '@/site/PageLinks.vue'
import PageProblem from '@/site/PageProblem.vue'
import EntryRow from './EntryRow.vue'
import { go, listPath, type Filter } from './router'
import type { Entry, Listing } from './types'
import { title, useLoad, wikiGet } from './wiki'

const props = defineProps<{ section: string; filter: Filter }>()
const { data, problem, reload } = useLoad(() => [props.section, props.filter], () => wikiGet<Listing>(listPath(props.section, props.filter)))
watch(data, (d) => { if (d) title(d.section.title) })

/** Neuer Filter heißt wieder Seite 1. */
const change = (next: Filter, replace = false) => go(listPath(props.section, { ...props.filter, seite: undefined, ...next }), replace)
const picked = (event: Event) => (event.target as HTMLSelectElement).value
const words = ref(props.filter.q ?? '')
watch(() => props.filter.q, (q) => { if ((q ?? '') !== words.value.trim()) words.value = q ?? '' })
let timer = 0
const typed = () => {
  clearTimeout(timer)
  timer = window.setTimeout(() => { if (words.value.trim() !== (props.filter.q ?? '')) change({ q: words.value.trim() }, true) }, 250)
}
/** Erst aufsteigend, dann absteigend, dann wieder die übliche Reihenfolge. */
function sort(column: number) {
  const now = props.filter.sort === String(column)
  change(!now ? { sort: String(column), ab: undefined } : !props.filter.ab ? { ab: 'true' } : { sort: undefined, ab: undefined })
}
const direction = (column: number) => (props.filter.sort !== String(column) ? undefined : props.filter.ab ? 'descending' : 'ascending')
const mark = (column: number) => { const d = direction(column); return d ? (d === 'ascending' ? ' ▲' : ' ▼') : '' }
const active = computed(() => ['org', 'gruppe', 'art', 'q'].some((k) => props.filter[k as keyof Filter] !== undefined))

const kinds = computed(() => {
  const found = new Map<string, Listing['tags']>()
  data.value?.tags.forEach((t) => found.set(t.kind ?? '', [...(found.get(t.kind ?? '') ?? []), t]))
  return [...found]
})
/** Überschriften nur in der üblichen Reihenfolge, sonst stünde vor fast jeder Zeile eine. */
const blocks = computed(() => {
  const list = data.value?.entries ?? []
  if (props.filter.sort !== undefined || props.filter.q) return [{ head: '', entries: list }]
  const result: { head: string; entries: Entry[] }[] = []
  for (const e of list) {
    const org = e.org ? ORG_NAMES[e.org as keyof typeof ORG_NAMES] ?? '' : ''
    const head = [props.filter.org ? '' : org, e.group].filter(Boolean).join(': ')
    if (result.at(-1)?.head !== head) result.push({ head, entries: [] })
    result.at(-1)!.entries.push(e)
  }
  return result
})
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data">
    <h1>{{ data.section.title }}</h1>
    <p class="muted">{{ data.section.about }}</p>
    <form class="filters" @submit.prevent>
      <input v-model="words" class="input" type="search" maxlength="100" :placeholder="`${data.section.title} filtern`" aria-label="Nach Namen filtern" @input="typed" />
      <select v-if="data.orgs.length > 1" class="input" aria-label="Organisation" :value="filter.org ?? ''" @change="change({ org: picked($event), gruppe: undefined, art: undefined })">
        <option value="">Alle Organisationen</option><option v-for="o in data.orgs" :key="o.key" :value="o.key">{{ o.label }} ({{ formatNumber(o.entries) }})</option>
      </select>
      <select v-if="data.groups.length > 1 || filter.gruppe !== undefined" class="input" aria-label="Gruppe" :value="filter.gruppe === undefined ? '*' : filter.gruppe" @change="change({ gruppe: picked($event) === '*' ? undefined : picked($event) })">
        <option value="*">Alle Gruppen</option><option v-for="g in data.groups" :key="g.key" :value="g.key">{{ g.label }} ({{ formatNumber(g.entries) }})</option>
      </select>
      <select v-if="data.tags.length" class="input" :aria-label="data.filter ?? ''" :value="filter.art ?? ''" @change="change({ art: picked($event), gruppe: undefined })">
        <option value="">{{ data.filter }}: alles</option>
        <optgroup v-for="[kind, list] in kinds" :key="kind" :label="kind"><option v-for="t in list" :key="t.key" :value="t.key">{{ t.label }} ({{ formatNumber(t.entries) }})</option></optgroup>
      </select>
      <button v-if="active" type="button" class="link" @click="words = ''; go(`/${section}`)">Filter löschen</button>
    </form>
    <p v-if="!data.total" class="sheet none">Dazu passt nichts. Nimm einen Filter heraus.</p>
    <div v-else class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th :aria-sort="direction(-1)"><button class="head" @click="sort(-1)">Name{{ mark(-1) }}</button></th>
            <th v-for="(c, i) in data.columns" :key="c.label" class="num" :aria-sort="direction(i)"><button class="head" @click="sort(i)">{{ c.label }}{{ mark(i) }}</button></th>
          </tr>
        </thead>
        <tbody v-for="(b, n) in blocks" :key="n">
          <tr v-if="b.head" class="group"><th :colspan="1 + data.columns.length" scope="rowgroup">{{ b.head }}</th></tr>
          <EntryRow v-for="e in b.entries" :key="e.path" :entry="e" :columns="data.columns" />
        </tbody>
      </table>
    </div>
    <div class="end"><span class="muted">{{ formatNumber(data.total) }} {{ data.total === 1 ? 'Eintrag' : 'Einträge' }}</span><PageLinks :page="data.page" :pages="data.pages" :to="(p) => listPath(section, { ...filter, seite: p > 1 ? String(p) : undefined })" /></div>
  </template>
</template>

<style scoped>
h1 { font-size: 30px; }
.filters { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 14px 0; }
.filters .input { flex: 1 1 180px; min-width: 0; max-width: 260px; }
.scroll { overflow-x: auto; }
.table { width: 100%; }
.head { padding: 0; background: none; border: 0; color: inherit; font: inherit; cursor: pointer; }
.head:hover { color: #fff; }
.group th { padding-top: 18px; color: #fff; font: 700 18px/1.2 var(--font-head); text-align: left; text-transform: none; letter-spacing: 0; }
.none { padding: 28px; text-align: center; }
.end { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; margin-top: 14px; }
@media (max-width: 600px) { .filters .input { flex-basis: 100%; max-width: none; } }
</style>
