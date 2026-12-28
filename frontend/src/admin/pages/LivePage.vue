<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import FmsBadge from '@/components/FmsBadge.vue'
import OrgIcon from '@/components/OrgIcon.vue'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import { SPECIAL_LABEL } from '@/lib/mission'
import type { Place } from '@/lib/types'
import { adminApi } from '../api'
import TargetSearch from '../components/TargetSearch.vue'
import DeployForm from '../live/DeployForm.vue'
import DeploymentList from '../live/DeploymentList.vue'
import { filterMissions, filterVehicles } from '../live/filter'
import LiveMap from '../live/LiveMap.vue'
import MissionPanel from '../live/MissionPanel.vue'
import type { Drawing, Shapes } from '../live/shapes'
import { useSituation } from '../live/situation'
import StagingPanel from '../live/StagingPanel.vue'
import VehicleActions from '../live/VehicleActions.vue'
import { useAdmin } from '../store'
import type { GlobalArea, Named, Position } from '../types'

/** Mehr Zeilen helfen niemandem, die Karte zeigt trotzdem alles. */
const MAX_ROWS = 200

const admin = useAdmin()
const { missions, vehicles, connected, serverNow } = useSituation()
const tab = ref<'situation' | 'create' | 'staging' | 'history'>('situation')
const missionId = ref<number>()
const vehicleId = ref<number>()
const drawing = ref<Drawing>()
const shapes = reactive<Shapes>({ point: undefined, staging: undefined, area: [], region: [] })
const focus = ref<Position & { key: number }>()

const AREAS_MS = 5000
const areas = ref<GlobalArea[]>([])
let areasTimer: ReturnType<typeof setInterval> | undefined
const loadAreas = async () => (areas.value = await adminApi.staging().catch(() => areas.value))
onMounted(() => {
  void loadAreas()
  areasTimer = setInterval(() => document.hidden || void loadAreas(), AREAS_MS)
})
onBeforeUnmount(() => clearInterval(areasTimer))

const filter = reactive({ text: '', special: false })
const player = ref<Named>()
const alliance = ref<Named>()
const active = computed(() => ({ ...filter, userId: player.value?.id, allianceId: alliance.value?.id }))
const isFiltered = computed(() => !!(filter.text.trim() || filter.special || player.value || alliance.value))
const shownMissions = computed(() => filterMissions(missions.value.values(), active.value))
const shownVehicles = computed(() => isFiltered.value
  ? filterVehicles(vehicles.value.values(), active.value, new Set(shownMissions.value.map((m) => m.id)))
  : [...vehicles.value.values()])

const vehicle = computed(() => (vehicleId.value === undefined ? undefined : vehicles.value.get(vehicleId.value)))
/** Ändert sich mit dem Einsatz und mit jedem seiner Fahrzeuge. */
const revision = computed(() => {
  const mission = missionId.value === undefined ? undefined : missions.value.get(missionId.value)
  return [mission?.version, ...[...vehicles.value.values()].filter((v) => v.missionId === missionId.value).map((v) => v.version)].join()
})
watch(missions, (map) => {
  if (missionId.value !== undefined && !map.has(missionId.value)) missionId.value = undefined
})

function openMission(id: number, center = false) {
  if (drawing.value) return
  tab.value = 'situation'
  vehicleId.value = undefined
  missionId.value = id
  const mission = missions.value.get(id)
  if (center && mission) focusOn(mission)
}
function openVehicle(id: number) {
  if (drawing.value) return
  tab.value = 'situation'
  missionId.value = undefined
  vehicleId.value = id
}
const focusOn = (p: Position) => (focus.value = { lat: p.lat, lon: p.lon, key: Date.now() })

function onMapClick(position: Position) {
  if (drawing.value === 'point' || drawing.value === 'staging') shapes[drawing.value] = position
  else if (drawing.value) shapes[drawing.value].push(position)
}
function reset(shape: Drawing) {
  if (shape === 'point' || shape === 'staging') shapes[shape] = undefined
  else shapes[shape] = []
}
watch(tab, () => {
  drawing.value = undefined
  reset('staging')
}, { flush: 'sync' })
function onSent() {
  void loadAreas()
  reset('point')
  reset('staging')
  reset('area')
  tab.value = 'history'
}

const place = ref('')
const places = ref<Place[]>([])
let timer: ReturnType<typeof setTimeout> | undefined
watch(place, (text) => {
  clearTimeout(timer)
  timer = setTimeout(async () => {
    const found = text.trim().length < 2 ? [] : await api.places(text).catch(() => [])
    if (text === place.value) places.value = found
  }, 200)
})
function goTo(target: Place) {
  places.value = []
  focusOn(target)
}
</script>

<template>
  <section class="live">
    <div class="map-area">
      <LiveMap
        :missions="shownMissions" :vehicles="shownVehicles" :vehicle-id="vehicleId" :drawing="drawing" :shapes="shapes"
        :areas="areas" :focus="focus" :server-now="serverNow" @mission="openMission" @vehicle="openVehicle" @area="tab = 'staging'" @click="onMapClick"
      />
      <div class="place" @keydown.esc="places = []">
        <input v-model="place" class="input" type="search" placeholder="Ort suchen" aria-label="Ort suchen" @keydown.enter.prevent="places[0] && goTo(places[0])" />
        <ul v-if="places.length"><li v-for="(p, i) in places" :key="i"><button @click="goTo(p)">{{ p.name }} <span class="muted">{{ p.postcode }}</span></button></li></ul>
      </div>
      <p v-if="!connected" class="offline" role="status">Verbindung wird wiederhergestellt …</p>
    </div>

    <aside>
      <div class="tabbar">
        <button :aria-pressed="tab === 'situation'" @click="tab = 'situation'">Lage</button>
        <button v-if="admin.can('LIVE_CONTROL')" :aria-pressed="tab === 'create'" @click="tab = 'create'">Einsatz erstellen</button>
        <button :aria-pressed="tab === 'staging'" @click="tab = 'staging'">Räume</button>
        <button :aria-pressed="tab === 'history'" @click="tab = 'history'">Erstellte Einsätze</button>
      </div>
      <div class="content">
        <DeployForm v-if="tab === 'create'" v-model:drawing="drawing" :shapes="shapes" :areas="areas" @reset="reset" @sent="onSent" />
        <StagingPanel v-else-if="tab === 'staging'" v-model:drawing="drawing" :areas="areas" :missions="missions" :shapes="shapes" :server-now="serverNow" @reset="reset" @changed="loadAreas" @focus="focusOn" @mission="openMission($event, true)" />
        <DeploymentList v-else-if="tab === 'history'" />
        <MissionPanel v-else-if="missionId !== undefined" :id="missionId" :key="missionId" v-model:drawing="drawing" :revision="revision" :areas="areas" :shapes="shapes" @areas="loadAreas" @reset="reset" @close="missionId = undefined" />
        <template v-else>
          <div v-if="vehicle" class="form selected">
            <div class="actions"><FmsBadge :status="vehicle.status" /> <strong>{{ vehicle.callsign }}</strong> <button class="btn btn-small" @click="vehicleId = undefined">Schließen</button></div>
            <p>{{ admin.vehicleType.get(vehicle.typeId)?.name }}, <button v-if="admin.can('PLAYERS_VIEW')" class="link" @click="admin.go('spieler', vehicle.userId)"><u>{{ vehicle.owner }}</u></button><template v-else>{{ vehicle.owner }}</template></p>
            <button v-if="vehicle.missionId && missions.has(vehicle.missionId)" class="link" @click="openMission(vehicle.missionId)">Einsatz: <u>{{ missions.get(vehicle.missionId)?.keyword }}</u></button>
            <VehicleActions v-bind="vehicle" />
          </div>
          <div class="form filter">
            <input v-model="filter.text" class="input" type="search" placeholder="Stichwort, Ort, Spieler oder Funkrufname" aria-label="Lage filtern" />
            <label class="check"><input v-model="filter.special" type="checkbox" /> Nur Admin-Einsätze und Events</label>
            <details v-if="admin.can('LIVE_CONTROL')" :open="!!(player || alliance)">
              <summary>Nur ein Spieler oder Verbund</summary>
              <div class="fields">
                <TargetSearch v-model="player" kind="players" label="Spieler" />
                <TargetSearch v-model="alliance" kind="alliances" label="Verbund" />
              </div>
            </details>
            <p class="muted">{{ formatNumber(shownMissions.length) }} Einsätze, {{ formatNumber(shownVehicles.length) }} Fahrzeuge unterwegs</p>
          </div>
          <button v-for="mission in shownMissions.slice(0, MAX_ROWS)" :key="mission.id" class="row" @click="openMission(mission.id, true)">
            <OrgIcon :org="mission.org" />
            <span>
              <strong>{{ mission.keyword }}</strong> <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span><br />
              <span class="muted">{{ mission.address }}<br />{{ mission.owner }}{{ mission.allianceTag ? ` [${mission.allianceTag}]` : '' }}, seit {{ formatDateTime(mission.createdAt) }}</span>
            </span>
            <span class="muted counts">{{ mission.onSite }} vor Ort<br />{{ mission.enroute }} Anfahrt</span>
          </button>
          <p v-if="shownMissions.length > MAX_ROWS" class="empty">Die Liste zeigt die ersten {{ MAX_ROWS }} Einsätze.</p>
          <p v-if="!shownMissions.length" class="empty">Keine offenen Einsätze.</p>
        </template>
      </div>
    </aside>
  </section>
</template>

<style scoped>
.live { display: grid; grid-template: minmax(0, 1fr) / minmax(0, 1fr) minmax(330px, 420px); height: 100%; }
.map-area { position: relative; min-height: 0; isolation: isolate; }
aside { display: flex; flex-direction: column; min-height: 0; border-left: 1px solid var(--line); }
.content { flex: 1; min-height: 0; overflow: auto; }
.place { position: absolute; z-index: 1000; top: 10px; right: 10px; width: min(260px, 60%); }
.place ul { margin: 2px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
.place li button { width: 100%; padding: 6px 8px; background: none; border: 0; text-align: left; }
.place li button:hover, .place li button:focus { background: var(--hover); }
.offline { position: absolute; z-index: 1000; bottom: 24px; left: 50%; translate: -50%; padding: 6px 12px; background: var(--brand-black); border: 1px solid var(--fms-3); border-radius: var(--radius); color: var(--fms-3); }
.selected { background: var(--surface-2); border-bottom: 1px solid var(--line); }
.selected .link { justify-self: start; }
.selected p .link { display: inline; }
.filter { border-bottom: 1px solid var(--line); }
.filter summary { cursor: pointer; }
.filter .fields { margin-top: 8px; }
.row { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: 10px; width: 100%; padding: 8px 14px; background: none; border: 0; border-bottom: 1px solid var(--line); text-align: left; overflow-wrap: anywhere; }
.row:hover { background: var(--surface-2); }
.counts { text-align: right; white-space: nowrap; }
@media (max-width: 1000px) { .live { grid-template: 45vh minmax(0, 1fr) / minmax(0, 1fr); } aside { border-left: 0; } }
/* Handy im Querformat: übereinander bliebe für beides kein Platz. */
@media (max-width: 1000px) and (max-height: 500px) { .live { grid-template: minmax(0, 1fr) / minmax(0, 1fr) minmax(0, 1fr); } }
</style>
