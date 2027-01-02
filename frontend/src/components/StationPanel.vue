<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import { BLOCK, chunks, listHeight, STATION_HEIGHT } from '@/lib/stationRows'
import type { Building, Org, StationSummary, Vehicle } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import BuildMenu from './BuildMenu.vue'
import CoverNotice from './CoverNotice.vue'
import ListBlock from './ListBlock.vue'
import StationItem from './StationItem.vue'

const game = useGame()
const search = ref('')
/** Eingeschaltete Filter. Leer = alle anzeigen. */
type Filter = Org | 'school' | 'alliance'
const filters = ref(new Set<Filter>())
const TABS: { key: Filter; label: string }[] = [
  ...ORG_KEYS.map((key) => ({ key, label: ORGS[key].name })),
  { key: 'school', label: 'Schulen' },
  { key: 'alliance', label: 'Verbund' },
]
/** Nur Filter, zu denen es auch Gebäude gibt. Ein eingeschalteter bleibt, damit man ihn wieder ausschalten kann. */
const tabs = computed(() => {
  const own = [...game.buildings.values()]
  return TABS.filter(({ key }) => filters.value.has(key) || own.some((b) => matches(b, key)))
})
const collapsed = ref(new Set<number>())

const orgOf = (b: Building) => game.buildingType.get(b.typeId)?.org ?? 'fire'
const matches = (b: Building, key: Filter) => key === 'school' ? b.classrooms > 0 : key === 'alliance' ? !!b.allianceId : orgOf(b) === key
const stations = computed(() => {
  const text = search.value.trim().toLowerCase()
  return [...game.buildings.values()]
    .filter((b) => !filters.value.size || [...filters.value].some((key) => matches(b, key)))
    .filter((b) => `${b.name} ${b.place}`.toLowerCase().includes(text))
})
const NONE: Vehicle[] = []
/** Die Liste in Stücken, die auf einmal gezeichnet oder übersprungen werden. */
const blocks = computed(() => chunks(stations.value, BLOCK).map((some) => {
  const entries = some.map((building) => ({ building, vehicles: game.byStation.get(building.id) ?? NONE }))
  return { entries, height: entries.reduce((sum, { building: b, vehicles }) => sum + STATION_HEIGHT + (b.slots && !collapsed.value.has(b.id) ? listHeight(vehicles.length) : 0), 0) }
}))

/** Eigene und globale Bereitstellungsräume, beim Suchen nach Namen gefiltert wie die Wachen. */
const areas = computed(() => (filters.value.size ? [] : [...game.stagingAreas.values()])
  .filter((a) => `${a.name} ${a.address}`.toLowerCase().includes(search.value.trim().toLowerCase()))
  .map((area) => {
    const own = [...game.vehicles.values()].filter((v) => v.stagingId === area.id)
    const there = own.filter((v) => v.status === 2).length
    return { area, text: own.length ? [there && `${there} bereit`, own.length - there && `${own.length - there} unterwegs`].filter(Boolean).join(' · ') : 'noch keine Fahrzeuge' }
  }))

function toggle(id: number) {
  if (!collapsed.value.delete(id)) collapsed.value.add(id)
}

function toggleFilter(key: Filter) {
  if (!filters.value.delete(key)) filters.value.add(key)
}

/** Zahlen je Wache, auf Wunsch eingeblendet und regelmäßig erneuert. */
const DAYS = 7
const RELOAD_MS = 30_000
const STORE = 'station-statistics'
const shown = ref(!viewedPlayer && localStorage.getItem(STORE) === '1')
const numbers = ref(new Map<number, StationSummary>())
let timer: ReturnType<typeof setTimeout> | undefined
async function load() {
  clearTimeout(timer)
  if (!shown.value) return
  // Ohne Meldung bei einem Fehler, der nächste Versuch kommt von selbst.
  const list = await api.stationSummaries(DAYS).catch(() => undefined)
  if (list) numbers.value = new Map(list.map((s) => [s.buildingId, s]))
  clearTimeout(timer)
  if (shown.value) timer = setTimeout(load, RELOAD_MS)
}
function toggleNumbers() {
  shown.value = !shown.value
  localStorage.setItem(STORE, shown.value ? '1' : '0')
  void load()
}
void load()
onBeforeUnmount(() => {
  shown.value = false
  clearTimeout(timer)
})
</script>

<template>
  <BasePanel title="Wachen">
    <template #actions>
      <button v-if="!viewedPlayer && game.buildings.size" class="btn btn-small" title="Wachenübersicht: wo noch Personal oder Ausbildungen fehlen" @click="game.dialog = { kind: 'staffing' }">Personal</button>
      <button v-if="!viewedPlayer && game.buildings.size && (!game.simple || shown)" class="btn btn-small" :class="{ on: shown }" :aria-pressed="shown" title="Verdienst und Einsätze je Wache einblenden" @click="toggleNumbers">Statistik</button>
      <BuildMenu />
    </template>
    <template #toolbar>
      <div v-if="game.buildings.size > (game.simple ? 5 : 1)" class="searching"><input v-model="search" class="input" type="search" placeholder="Wachen suchen" aria-label="Wachen suchen" /></div>
      <div v-if="tabs.length > 1 && (!game.simple || game.buildings.size > 5 || filters.size)" class="filter" role="group" aria-label="Wachen filtern">
        <button v-for="{ key, label } in tabs" :key="key" class="btn btn-small" :class="{ on: filters.has(key) }" :aria-pressed="filters.has(key)" @click="toggleFilter(key)">{{ label }}</button>
        <button v-if="filters.size" class="btn btn-small all" @click="filters.clear()">Alle anzeigen</button>
      </div>
    </template>
    <CoverNotice />
    <div v-for="{ area, text } in areas" :key="`a${area.id}`" class="station">
      <button class="link name" title="Auf der Karte zeigen" @click="game.focusOn(area.lat, area.lon)">
        <svg class="flag" viewBox="0 0 24 24" width="14" height="14" aria-hidden="true"><path d="M6 21V4M6 4.5h11l-3 3.5 3 3.5H6M3.5 21h5" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" /></svg>
        <span class="words">{{ area.name }} <span class="muted">{{ area.userId ? '' : 'für alle · ' }}{{ text }}</span></span>
      </button>
      <button class="btn btn-small btn-quiet" @click="game.dialog = { kind: 'staging', id: area.id }">Details</button>
    </div>
    <ListBlock v-for="(block, i) in blocks" :key="i" v-slot="{ near }" :height="block.height">
      <StationItem
        v-for="{ building, vehicles } in block.entries" :key="building.id" :building="building" :vehicles="vehicles" :collapsed="collapsed.has(building.id)" :near="near"
        :numbers="shown ? numbers.get(building.id) : undefined" :days="DAYS" @toggle="toggle(building.id)"
      />
    </ListBlock>
    <p v-if="!stations.length" class="empty">
      {{ game.buildings.size ? 'Keine Wache gefunden.' : 'Du hast noch keine Wache.' }}
    </p>
  </BasePanel>
</template>

<style scoped>
.searching { padding: 0 10px 8px; }
.searching .input { padding: 5px 10px; }
.filter { display: flex; flex-wrap: wrap; gap: 4px; padding: 0 10px 8px; }
.on, .on:hover { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.all { margin-left: auto; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px 5px 10px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.words { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.name .muted { display: block; font-size: 13px; font-weight: 400; }
.name:hover { text-decoration: none; }
.flag { flex: none; }
@media (max-width: 700px) { .filter { flex-wrap: nowrap; overflow-x: auto; } .filter .btn { flex: none; } }
</style>
