<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { formatDate, formatNumber, formatRelative } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import { formatStamp, plainStamp, formatUntil, isActive } from '../dates'
import PageTitle from '../components/PageTitle.vue'
import PageTurner from '../components/PageTurner.vue'
import SortHead from '../components/SortHead.vue'
import { csv, download } from '../insights'
import { openRow, useTyping } from '../lists'
import { useAdmin } from '../store'
import type { PlayerFilter, PlayerRow, PlayerSearch, PlayerSort } from '../types'
import PlayerDetail from './players/PlayerDetail.vue'

const PAGE = 50
const FILTERS: Record<PlayerFilter, string> = {
  ALL: 'Alle Spieler', ONLINE: 'Gerade online', ACTIVE: 'In den letzten 7 Tagen aktiv', AWAY: 'Seit 30 Tagen weg', NEW: 'Neu in den letzten 7 Tagen', EMPTY: 'Ohne Gebäude', LONELY: 'Ohne Verbund',
  TEAM: 'Team', SOCIAL: 'Social-Media-Accounts', WARNED: 'Verwarnt', MUTED: 'Stummgeschaltet', BANNED: 'Gesperrt', UNCONFIRMED: 'E-Mail nicht bestätigt',
}
const COLUMNS: { sort?: PlayerSort; label: string; num?: boolean }[] = [
  { sort: 'NUMBER', label: 'Nr.' }, { sort: 'NAME', label: 'Name' }, { label: 'E-Mail' }, { label: 'Rolle' }, { sort: 'RANK', label: 'Rang' }, { sort: 'CREDITS', label: 'Credits', num: true },
  { sort: 'ALLIANCE', label: 'Verbund' }, { sort: 'BUILDINGS', label: 'Gebäude', num: true }, { sort: 'VEHICLES', label: 'Fahrzeuge', num: true }, { sort: 'CREATED', label: 'Registriert' }, { sort: 'SEEN', label: 'Zuletzt aktiv' },
]
const admin = useAdmin()
const text = ref('')
/** Was gerade gezeigt wird. Der Suchtext kommt erst nach einer kurzen Pause dazu, damit Blättern nicht mit halb getippten Eingaben mischt. */
const search = reactive<PlayerSearch>({ q: '', page: 0, filter: 'ALL', sort: 'SEEN', ascending: false })
const rows = ref<PlayerRow[]>()
const counts = ref<Record<PlayerFilter, number>>()
const exporting = ref(false)
let latest = 0

async function load() {
  const wanted = ++latest
  const [result, found] = await Promise.all([admin.attempt(() => adminApi.players(search)), adminApi.playerCounts(search.q).catch(() => undefined)])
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
function sort(by: PlayerSort) {
  search.ascending = search.sort === by ? !search.ascending : by === 'NAME' || by === 'ALLIANCE' || by === 'NUMBER'
  search.sort = by
  search.page = 0
  void load()
}

/** Alle Seiten der Auswahl, ohne E-Mail-Adressen: Die gehören nicht in herumliegende Dateien. */
async function save() {
  exporting.value = true
  const all: PlayerRow[] = []
  // Nach Nummer, denn „Zuletzt aktiv“ ändert sich während des Blätterns.
  const wanted = { ...search, sort: 'NUMBER' as const, ascending: true }
  for (let page = 0; ; page++) {
    const part = await admin.attempt(() => adminApi.players({ ...wanted, page }))
    if (!part) break
    all.push(...part)
    if (part.length < PAGE) {
      download(`Spieler ${FILTERS[wanted.filter]}`, csv(['Nummer', 'Name', 'Rolle', 'Rang', 'Rangpunkte', 'Credits', 'Verbund', 'Gebäude', 'Fahrzeuge', 'Registriert', 'Zuletzt aktiv'],
        all.map((r) => [r.id, r.name, admin.roleName(r.role), rankAt(admin.ranks, r.rankPoints)?.name, r.rankPoints, r.credits, r.alliance, r.buildings, r.vehicles, plainStamp(r.createdAt), r.lastSeen && plainStamp(r.lastSeen)])))
      break
    }
  }
  exporting.value = false
}
onMounted(load)
// Nach der Rückkehr aus der Detailansicht können sich Zeilen geändert haben.
watch(() => admin.id, (id) => id === undefined && load())
</script>

<template>
  <PlayerDetail v-if="admin.id" :id="parseInt(admin.id)" :key="admin.id.split('/')[0]" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="now">
      <PageTitle />
      <input v-model="text" class="input" type="search" placeholder="Name, E-Mail, Nummer oder IP" aria-label="Spieler suchen" />
      <select v-model="search.filter" class="input" aria-label="Welche Spieler" @change="submit"><option v-for="(label, key) in FILTERS" :key="key" :value="key">{{ label }}{{ counts ? ` (${formatNumber(counts[key])})` : '' }}</option></select>
      <button type="button" class="btn" :disabled="exporting || !rows?.length" @click="save">{{ exporting ? 'Wird gesammelt …' : 'Als CSV speichern' }}</button>
    </form>
    <div class="scroll tall">
      <table class="table">
        <thead>
          <tr>
            <template v-for="column in COLUMNS" :key="column.label">
              <SortHead v-if="column.sort" :by="column.sort" :label="column.label" :num="column.num" :sort="search.sort" :ascending="search.ascending" @sort="sort" />
              <th v-else :class="{ num: column.num }">{{ column.label }}</th>
            </template>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id" class="go" @click="openRow($event, () => admin.go('spieler', row.id))">
            <td class="muted">{{ row.id }}</td>
            <td>
              <a :href="`/admin/spieler/${row.id}`" :class="{ online: row.online }" :title="row.online ? 'Gerade online' : undefined" @click.exact.prevent="admin.go('spieler', row.id)">{{ row.name }}</a>
              <span v-if="row.social" class="tag">Social Media</span>
              <span v-if="row.bannedUntil && isActive(row.bannedUntil)" class="tag tag-bad" :title="formatUntil(row.bannedUntil)">gesperrt</span>
            </td>
            <td class="mail" :title="row.email">{{ row.email ?? '–' }}</td>
            <td>{{ admin.roleName(row.role) }}</td>
            <td :title="`${formatNumber(row.rankPoints)} Punkte`">{{ rankAt(admin.ranks, row.rankPoints)?.name }}</td>
            <td class="num">{{ formatNumber(row.credits) }}</td>
            <td>{{ row.alliance ?? '–' }}</td>
            <td class="num">{{ row.buildings }}</td>
            <td class="num">{{ row.vehicles }}</td>
            <td :title="formatStamp(row.createdAt)">{{ formatDate(row.createdAt) }}</td>
            <td class="seen" :title="row.lastSeen && formatStamp(row.lastSeen)">{{ row.lastSeen ? formatRelative(row.lastSeen, Date.now()) : '–' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-if="rows && !rows.length" icon="search" title="Keine Spieler gefunden" />
    <PageTurner v-if="rows" :page="search.page" :size="PAGE" :shown="rows.length" :total="counts?.[search.filter]" @turn="turn" />
  </section>
</template>

<style scoped>
.mail { max-width: 170px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.seen { white-space: nowrap; }
</style>
