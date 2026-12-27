<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { useGame } from '@/game'
import { fittedType } from '@/lib/drone'
import { useGuide } from '@/guide'
import { isUnfinished, remaining } from '@/lib/construction'
import { api, viewedPlayer } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { imageUrl } from '@/lib/graphics'
import { notReadyReason } from '@/lib/staff'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import { kindOf } from '@/lib/volunteers'
import type { Building, Org, StationSummary } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import BuildMenu from './BuildMenu.vue'
import FmsBadge from './FmsBadge.vue'
import MusterLine from './MusterLine.vue'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const guide = useGuide()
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
/** Eigenes Zeichen der Wache oder das aus dem Grafikpack, wie auf der Karte. */
const kindName = (b: Building) => kindOf(b, game.buildingType.get(b.typeId))?.name
const symbolOf = (b: Building) => game.looks.icon(b.userId, b.id, game.buildingType.get(b.typeId)?.key)
const matches = (b: Building, key: Filter) => key === 'school' ? b.classrooms > 0 : key === 'alliance' ? !!b.allianceId : orgOf(b) === key
const stations = computed(() => {
  const text = search.value.trim().toLowerCase()
  const vehicles = [...game.vehicles.values()]
  return [...game.buildings.values()]
    .filter((b) => !filters.value.size || [...filters.value].some((key) => matches(b, key)))
    .filter((b) => `${b.name} ${b.place}`.toLowerCase().includes(text))
    .map((building) => ({ building, vehicles: vehicles.filter((v) => v.buildingId === building.id) }))
})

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
    <div v-for="{ area, text } in areas" :key="`a${area.id}`" class="station">
      <button class="link name" title="Auf der Karte zeigen" @click="game.focusOn(area.lat, area.lon)">
        <svg class="flag" viewBox="0 0 24 24" width="14" height="14" aria-hidden="true"><path d="M6 21V4M6 4.5h11l-3 3.5 3 3.5H6M3.5 21h5" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" /></svg>
        <span class="words">{{ area.name }} <span class="muted">{{ area.userId ? '' : 'für alle · ' }}{{ text }}</span></span>
      </button>
      <button class="btn btn-small btn-quiet" @click="game.dialog = { kind: 'staging', id: area.id }">Details</button>
    </div>
    <section v-for="{ building, vehicles } in stations" :key="building.id">
      <div class="station">
        <button class="link name" :aria-expanded="!collapsed.has(building.id)" @click="toggle(building.id)">
          <svg v-if="building.slots" class="arrow" viewBox="0 0 10 10" width="9" height="9" aria-hidden="true"><path d="M3 1l4 4-4 4" fill="none" stroke="currentColor" stroke-width="1.8" /></svg>
          <img v-if="symbolOf(building)" class="symbol" :src="imageUrl(symbolOf(building)!)" alt="" />
          <OrgIcon v-else :org="orgOf(building)" :size="14" />
          <span class="words">{{ building.name }} <span class="muted">
            <template v-if="building.allianceId">Verbund · </template>
            <template v-if="kindName(building)">{{ kindName(building) }} · </template>
            <template v-else-if="building.volunteer">{{ orgOf(building) === 'fire' ? 'FF' : 'Ehrenamt' }} · </template>
            <template v-if="building.constructions.length"><span class="work">{{ isUnfinished(building) ? 'im Bau' : 'Ausbau' }}, noch {{ formatDuration(remaining(building.constructions[0]!, game.now)) }}</span> </template>
            <template v-if="building.slots">{{ game.takenSlots(building) }}/{{ building.slots }}</template>
            <template v-if="building.personnelCapacity"> · Personal {{ building.personnel }}/{{ building.personnelCapacity }}</template>
            <template v-if="building.control"><template v-if="building.slots"> · </template>{{ building.control.kind }} · Disponenten {{ building.control.dispatchers.length }}/{{ game.limits.dispatchers + building.control.gear.desks }}</template>
            <template v-if="building.classrooms">Lehrgänge {{ building.courses.length }}/{{ building.classrooms }}</template>
            <template v-if="building.beds"><template v-if="building.slots"> · </template>Betten {{ building.occupied }}/{{ building.beds }}</template>
            <template v-if="building.cells"> · Zellen {{ building.occupied }}/{{ building.cells }}</template>
          </span></span>
        </button>
        <button class="btn btn-small btn-quiet" :data-guide="building.id === guide.station?.id ? 'station-details' : undefined" @click="game.dialog = { kind: 'building', id: building.id }">Details</button>
      </div>
      <button v-if="shown && numbers.get(building.id)" class="numbers" :aria-label="`${building.name}: Statistik öffnen`" @click="game.dialog = { kind: 'building', id: building.id, tab: 'statistics' }">
        <span><b>{{ formatNumber(numbers.get(building.id)!.credits) }}</b> Credits</span>
        <span><b>{{ formatNumber(numbers.get(building.id)!.driven) }}</b> gefahren</span>
        <span><b>{{ formatNumber(numbers.get(building.id)!.generated) }}</b> entstanden</span>
        <span><b>{{ numbers.get(building.id)!.open }}/{{ game.stationLimit(building.id) }}</b> offen</span>
        <small>{{ DAYS }} Tage</small>
      </button>
      <MusterLine :building="building" />
      <div v-if="building.slots" class="fold" :class="{ closed: collapsed.has(building.id) }" :inert="collapsed.has(building.id)"><ul>
        <li v-for="vehicle in vehicles" :key="vehicle.id">
          <FmsBadge :status="game.statusOf(vehicle)" />
          <button class="link" title="Auf der Karte zeigen" @click="game.locate(vehicle)">{{ vehicle.callsign }}</button>
          <span class="muted">{{ game.vehicleType.get(vehicle.typeId)?.shortName }}<template v-if="vehicle.reserve"> · Reserve</template></span>
          <button class="btn btn-small btn-quiet more" :aria-label="`${vehicle.callsign}: Details`" @click="game.dialog = { kind: 'vehicle', id: vehicle.id }">Details</button>
          <small v-if="vehicle.status === 6" class="reason">{{ notReadyReason(vehicle, fittedType(game.vehicleType.get(vehicle.typeId), vehicle), game.trainings, building.volunteer ? game.limits.minBreathing : 0) }}</small>
          <small v-else-if="vehicle.stagingId" class="reason calm">{{ vehicle.status === 2 ? 'Steht im' : 'Gehört zum' }} Raum „{{ game.stagingAreas.get(vehicle.stagingId)?.name }}“</small>
        </li>
        <li v-if="!vehicles.length" class="muted">Noch keine Fahrzeuge. Kaufe das erste unter „Details“.</li>
      </ul></div>
    </section>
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
.numbers { display: flex; flex-wrap: wrap; gap: 2px 14px; width: 100%; padding: 5px 10px 5px 27px; background: none; border: 0; border-bottom: 1px solid var(--line); color: var(--text-muted); font-size: 13px; text-align: left; cursor: pointer; }
.numbers:hover { background: var(--surface-2); }
.numbers b { color: #fff; }
.numbers small { margin-left: auto; }
.all { margin-left: auto; }
.station { display: flex; align-items: center; gap: 8px; padding: 5px 8px 5px 10px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.name { flex: 1; display: flex; align-items: center; gap: 8px; color: #fff; font-weight: 600; }
.symbol { flex: none; width: 24px; height: 24px; object-fit: contain; }
.words { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.name .muted { display: block; font-size: 13px; font-weight: 400; }
.arrow { flex: none; color: var(--text-muted); transition: rotate var(--calm) var(--ease); }
[aria-expanded='true'] .arrow { rotate: 90deg; }
.fold { display: grid; grid-template-rows: 1fr; transition: grid-template-rows var(--calm) var(--ease); }
.fold.closed { grid-template-rows: 0fr; }
.fold > ul { min-height: 0; overflow: hidden; }
.fold.closed > ul { padding-block: 0; }
ul { margin: 0; padding: 4px 8px 8px 16px; list-style: none; transition: padding var(--calm) var(--ease); }
.name:hover { text-decoration: none; }
.work { color: #e0a526; }
.more { margin-left: auto; }
.reason { flex-basis: 100%; padding-left: 28px; color: var(--fms-3); }
li .calm { color: var(--text-muted); }
.flag { flex: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 3px 0; }
li > .link { flex: 1 1 110px; min-width: 0; text-align: left; overflow-wrap: anywhere; }
@media (max-width: 700px) { .filter { flex-wrap: nowrap; overflow-x: auto; } .filter .btn { flex: none; } }
</style>
