<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { formatDate, formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import PageTitle from '../components/PageTitle.vue'
import PageTurner from '../components/PageTurner.vue'
import SortHead from '../components/SortHead.vue'
import { openRow, useTyping } from '../lists'
import { useAdmin } from '../store'
import type { AllianceFilter, AllianceRow, AllianceSearch, AllianceSort } from '../types'
import AdList from './alliances/AdList.vue'
import AllianceDetail from './alliances/AllianceDetail.vue'
import CreateAlliance from './alliances/CreateAlliance.vue'

/** Zeilen je Seite, wie in AllianceAdminService.list. */
const PAGE = 50
const FILTERS: Record<AllianceFilter, string> = {
  ALL: 'Alle Verbünde', ACTIVE: 'In den letzten 7 Tagen aktiv', ASLEEP: 'Seit 7 Tagen niemand da', ALONE: 'Nur ein Mitglied', BUSY: 'Mit offenen Einsätzen', NEW: 'Neu in den letzten 7 Tagen',
}
const COLUMNS: { by: AllianceSort; label: string; num?: boolean }[] = [
  { by: 'MEMBERS', label: 'Mitglieder', num: true }, { by: 'ACTIVE', label: 'Aktiv (7 Tage)', num: true }, { by: 'TREASURY', label: 'Kasse', num: true },
  { by: 'TAX', label: 'Abgabe', num: true }, { by: 'MISSIONS', label: 'Offene Einsätze', num: true }, { by: 'CREATED', label: 'Gegründet' },
]
const admin = useAdmin()
const rows = ref<AllianceRow[]>()
const counts = ref<Record<AllianceFilter, number>>()
const text = ref('')
const search = reactive<AllianceSearch>({ q: '', page: 0, filter: 'ALL', sort: 'MEMBERS', ascending: false })
const creating = ref(false)
let latest = 0

async function load() {
  const wanted = ++latest
  const [result, found] = await Promise.all([admin.attempt(() => adminApi.alliances(search)), adminApi.allianceCounts(search.q).catch(() => undefined)])
  if (wanted !== latest) return
  if (result) rows.value = result
  counts.value = found
}
function submit() {
  search.q = text.value.trim()
  search.page = 0
  void load()
}
const now = useTyping(() => text.value, submit)
function turn(page: number) {
  search.page = page
  void load()
}
function sort(by: AllianceSort) {
  search.ascending = search.sort === by ? !search.ascending : by === 'NAME' || by === 'TAG'
  search.sort = by
  search.page = 0
  void load()
}
onMounted(load)
watch(() => admin.id, (id) => id === undefined && load())
</script>

<template>
  <AllianceDetail v-if="admin.id" :id="parseInt(admin.id)" :key="admin.id.split('/')[0]" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="now">
      <PageTitle />
      <input v-model="text" class="input" type="search" placeholder="Name, Kürzel oder Nummer" aria-label="Verbünde durchsuchen" />
      <select v-model="search.filter" class="input" aria-label="Welche Verbünde" @change="submit"><option v-for="(label, key) in FILTERS" :key="key" :value="key">{{ label }}{{ counts ? ` (${formatNumber(counts[key])})` : '' }}</option></select>
      <button v-if="admin.can('ALLIANCES_EDIT')" type="button" class="btn btn-primary" @click="creating = true">Verbund anlegen</button>
    </form>
    <div class="scroll tall">
      <table class="table">
        <thead>
          <tr>
            <SortHead by="NAME" label="Name" :sort="search.sort" :ascending="search.ascending" @sort="sort" />
            <SortHead by="TAG" label="Kürzel" :sort="search.sort" :ascending="search.ascending" @sort="sort" />
            <th>Leitung</th>
            <SortHead v-for="c in COLUMNS" :key="c.by" :by="c.by" :label="c.label" :num="c.num" :sort="search.sort" :ascending="search.ascending" @sort="sort" />
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id" class="go" @click="openRow($event, () => admin.go('verbuende', row.id))">
            <td><a :href="`/admin/verbuende/${row.id}`" @click.exact.prevent="admin.go('verbuende', row.id)">{{ row.name }}</a></td>
            <td>{{ row.tag }}</td>
            <td>{{ row.leader ?? '–' }}</td>
            <td class="num">{{ row.members }}</td>
            <td class="num">{{ row.activeMembers }}</td>
            <td class="num">{{ formatNumber(row.treasury) }}</td>
            <td class="num">{{ row.taxPercent }} %</td>
            <td class="num">{{ row.openMissions }}</td>
            <td>{{ formatDate(row.createdAt) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-if="rows && !rows.length" icon="search" title="Keine Verbünde gefunden" />
    <PageTurner v-if="rows" :page="search.page" :size="PAGE" :shown="rows.length" :total="counts?.[search.filter]" @turn="turn" />
    <AdList />
    <CreateAlliance v-if="creating" @close="creating = false" />
  </section>
</template>
