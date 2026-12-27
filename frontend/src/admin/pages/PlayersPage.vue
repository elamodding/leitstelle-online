<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../api'
import { formatStamp, formatUntil, isActive } from '../dates'
import { csv, download } from '../insights'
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
/** Was gerade gezeigt wird. Der Suchtext kommt erst mit dem Absenden dazu, damit Blättern nicht mit halb getippten Eingaben mischt. */
const search = reactive<PlayerSearch>({ q: '', page: 0, filter: 'ALL', sort: 'SEEN', ascending: false })
const rows = ref<PlayerRow[]>()
const exporting = ref(false)
let latest = 0

async function load() {
  const wanted = ++latest
  const result = await admin.attempt(() => adminApi.players(search))
  if (result && wanted === latest) rows.value = result
}
function submit() {
  search.q = text.value.trim()
  search.page = 0
  void load()
}
function turn(step: number) {
  search.page += step
  void load()
}
function sort(by: PlayerSort) {
  search.ascending = search.sort === by ? !search.ascending : by === 'NAME' || by === 'ALLIANCE' || by === 'NUMBER'
  search.sort = by
  search.page = 0
  void load()
}
const order = (by?: PlayerSort) => (by && search.sort === by ? (search.ascending ? 'ascending' : 'descending') : undefined)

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
        all.map((r) => [r.id, r.name, admin.roleName(r.role), rankAt(admin.ranks, r.rankPoints)?.name, r.rankPoints, r.credits, r.alliance, r.buildings, r.vehicles, formatStamp(r.createdAt), r.lastSeen && formatStamp(r.lastSeen)])))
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
  <PlayerDetail v-if="admin.id" :id="Number(admin.id)" :key="admin.id" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="submit">
      <h1>Spieler</h1>
      <input v-model="text" class="input" type="search" placeholder="Name, E-Mail, Nummer oder IP" aria-label="Spieler suchen" />
      <button class="btn">Suchen</button>
      <select v-model="search.filter" class="input" aria-label="Welche Spieler" @change="submit"><option v-for="(label, key) in FILTERS" :key="key" :value="key">{{ label }}</option></select>
      <button type="button" class="btn" :disabled="exporting || !rows?.length" @click="save">{{ exporting ? 'Wird gesammelt …' : 'Als CSV speichern' }}</button>
    </form>
    <div class="scroll">
      <table class="table">
        <thead>
          <tr>
            <th v-for="column in COLUMNS" :key="column.label" :class="{ num: column.num }" :aria-sort="order(column.sort)">
              <button v-if="column.sort" type="button" class="sorter" @click="sort(column.sort)">{{ column.label }}<span aria-hidden="true">{{ order(column.sort) ? (search.ascending ? ' ▴' : ' ▾') : '' }}</span></button>
              <template v-else>{{ column.label }}</template>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td class="muted">{{ row.id }}</td>
            <td>
              <button type="button" class="link" @click="admin.go('spieler', row.id)">{{ row.name }}</button>
              <span v-if="row.social" class="tag">Social Media</span>
              <span v-if="row.bannedUntil && isActive(row.bannedUntil)" class="tag tag-bad" :title="formatUntil(row.bannedUntil)">gesperrt</span>
            </td>
            <td>{{ row.email ?? '–' }}</td>
            <td>{{ admin.roleName(row.role) }}</td>
            <td :title="`${formatNumber(row.rankPoints)} Punkte`">{{ rankAt(admin.ranks, row.rankPoints)?.name }}</td>
            <td class="num">{{ formatNumber(row.credits) }}</td>
            <td>{{ row.alliance ?? '–' }}</td>
            <td class="num">{{ row.buildings }}</td>
            <td class="num">{{ row.vehicles }}</td>
            <td>{{ formatStamp(row.createdAt) }}</td>
            <td>{{ row.lastSeen ? formatStamp(row.lastSeen) : '–' }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="rows && !rows.length" class="empty">Keine Spieler gefunden.</p>
    <nav class="actions" aria-label="Seiten">
      <button type="button" class="btn" :disabled="search.page === 0" @click="turn(-1)">Zurück</button>
      <span class="muted">Seite {{ search.page + 1 }}</span>
      <button type="button" class="btn" :disabled="(rows?.length ?? 0) < PAGE" @click="turn(1)">Weiter</button>
    </nav>
  </section>
</template>

<style scoped>
.sorter { padding: 0; background: none; border: 0; color: inherit; font: inherit; cursor: pointer; white-space: nowrap; }
.sorter:hover { color: #fff; }
</style>
