<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { isHome } from '@/lib/courses'
import { droneChoice } from '@/lib/drone'
import { formatWay } from '@/lib/format'
import { pictureOf as packPicture } from '@/lib/graphics'
import { contribution, lacking } from '@/lib/needs'
import { useSorting } from '@/lib/sorting'
import type { Mission, TravelTime, Vehicle } from '@/lib/types'
import { availability, inRange, neededTrainings, neededTypes, VEHICLE_TABS } from '@/lib/vehicles'
import DroneSwitch from './DroneSwitch.vue'
import FmsBadge from './FmsBadge.vue'
import LoadSwitch from './LoadSwitch.vue'
import PrealertTag from './PrealertTag.vue'
import SortBar from './SortBar.vue'
import VehicleDrawing from './VehicleDrawing.vue'

const BUSY_TAB = 'busy'

const props = defineProps<{
  mission: Mission
  candidates: Vehicle[]
  selected: ReadonlyMap<number, unknown>
  times: ReadonlyMap<number, TravelTime>
  loading: boolean
  /** Abfrage der Fahrzeiten gescheitert. Dann ist nichts über die Erreichbarkeit bekannt. */
  failed: boolean
}>()
/** Gebundene Fahrzeuge verlassen ihren Einsatz sofort, statt ihn erst zu beenden. */
const immediate = defineModel<boolean>('immediate', { required: true })
const emit = defineEmits<{ toggle: [vehicle: Vehicle] }>()
const game = useGame()
const tab = ref('all')
const text = ref('')

const { typeOf } = game
/** Wo es steht: im Bereitstellungsraum oder auf seiner Wache. */
const station = (v: Vehicle) => (v.stagingId && game.stagingAreas.get(v.stagingId)?.name) || (game.buildings.get(v.buildingId)?.name ?? '')
const seconds = (v: Vehicle) => props.times.get(v.id)?.seconds ?? Number.MAX_SAFE_INTEGER
/** Alle Plätze für Folgeeinsätze belegt. Sofort abziehen geht trotzdem. */
const full = (v: Vehicle) => !immediate.value && availability(v, props.mission.id) === 'busy' && v.nextMissionIds.length >= game.limits.followUps
const blocked = (v: Vehicle) => unreachable(v) || full(v)
const keywordOf = (id: number) => game.missions.get(id)?.keyword ?? 'weiterer Einsatz'
/** Erst wenn die Fahrzeiten da sind, steht fest, dass keine Straße hinführt. */
const unreachable = (v: Vehicle) => !props.loading && !props.failed && !props.times.has(v.id)

const near = computed(() =>
  props.candidates.filter((v) => !game.me || inRange(typeOf(v), props.times.get(v.id), game.me.settings)),
)
const free = computed(() => near.value.filter((v) => availability(v, props.mission.id) === 'free'))
const busy = computed(() => near.value.filter((v) => availability(v, props.mission.id) === 'busy'))
const tabs = computed(() => [
  ...VEHICLE_TABS.map(({ key, label, matches }) => ({
    key,
    label,
    vehicles: free.value.filter((v) => {
      const type = typeOf(v)
      return type && matches(type)
    }),
  })),
  { key: BUSY_TAB, label: 'Weiteralarmieren', vehicles: busy.value },
])
/** Leere Arten sagen Neuen nichts. */
const shownTabs = computed(() => (game.simple ? tabs.value.filter((t) => t.key === 'all' || t.key === tab.value || t.vehicles.length) : tabs.value))
const rows = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const list = tabs.value.find((t) => t.key === tab.value)?.vehicles ?? []
  return list.filter((v) => `${v.callsign} ${typeOf(v)?.shortName} ${loaded(v)} ${station(v)}`.toLowerCase().includes(needle))
})
const hidden = computed(() => props.candidates.length - near.value.length)
const types = computed(() => neededTypes(props.mission))
const equipment = computed(() => neededTypes(props.mission, props.mission.helpfulEquipment))
const missingTrainings = computed(() => neededTrainings(props.mission, game.trainings))
/** Beim MTF Drohne zählt, was gerade mitkommt. */
const suits = (v: Vehicle) => types.value.has(v.typeId) && (!droneChoice(typeOf(v)) || !!helps(v))
const needed = (v: Vehicle) => suits(v) || v.equipment.some((id) => equipment.value.has(id)) || missingTrainings.value.some((t) => v.trainings[t.key])
const open = computed(() => lacking(props.mission))
/** Was es vom Fehlenden mitbringt. */
const helps = (v: Vehicle) => open.value.filter((r) => contribution(r, v, game) > 0).map((r) => r.label).join(', ')
/** Anhänger, Abrollbehälter und Rollcontainer, die mit ausrücken. */
const loaded = (v: Vehicle) => v.equipment.map((id) => game.equipmentType.get(id)?.shortName).filter(Boolean).join(', ')
/** Fahrzeuge je Wache, die überhaupt etwas zu verladen hat. */
const stationed = computed(() => {
  const result = new Map<number, Vehicle[]>()
  for (const v of game.vehicles.values()) {
    if (!game.buildings.get(v.buildingId)?.equipment.length) continue
    const list = result.get(v.buildingId)
    if (list) list.push(v)
    else result.set(v.buildingId, [v])
  }
  return result
})
/** Bild aus dem Grafikpack, sonst die Zeichnung der Fahrzeugart. */
const pictureOf = (v: Vehicle) => packPicture(game.looks.vehicle(v.userId, v.buildingId, typeOf(v)?.key))
const { sorted, sortBy, ariaSort } = useSorting(
  rows,
  // Zuerst, was hier gebraucht wird, darin das nächste oben.
  { fit: (v) => (needed(v) ? 0 : 1e9) + Math.min(seconds(v), 9e8), status: (v) => v.status, name: (v) => v.callsign, time: seconds, station },
  'fit',
)

function toggle(vehicle: Vehicle) {
  if (!blocked(vehicle)) emit('toggle', vehicle)
}

const SORTS = [
  { key: 'fit', label: 'Bedarf' }, { key: 'time', label: 'Fahrzeit' }, { key: 'name', label: 'Fahrzeug' }, { key: 'station', label: 'Wache' }, { key: 'status', label: 'Status' },
] as const
/** Nach Bedarf sortiert steht oben, was der Einsatz braucht, und darunter der Rest. */
const groups = computed(() => {
  if (ariaSort('fit') === 'none') return [{ title: '', vehicles: sorted.value }]
  const parts = [{ title: 'Wird hier gebraucht', vehicles: sorted.value.filter(needed) }, { title: 'Weitere Fahrzeuge', vehicles: sorted.value.filter((v) => !needed(v)) }]
  return (ariaSort('fit') === 'descending' ? parts.reverse() : parts).filter((g) => g.vehicles.length)
})
/** Das erste Fahrzeug der Liste, auf das die Einführung zeigt. */
const firstId = computed(() => groups.value[0]?.vehicles[0]?.id)
/** Weg im Vergleich zum weitesten sichtbaren Fahrzeug. */
const farthest = computed(() => Math.max(1, ...rows.value.map((v) => props.times.get(v.id)?.seconds ?? 0)))
</script>

<template>
  <div v-if="!game.simple || shownTabs.length > 2 || busy.length || tab !== 'all'" class="tabs" role="group" aria-label="Fahrzeuge nach Art">
    <button
      v-for="item in shownTabs" :key="item.key" type="button" class="btn btn-small" :class="{ on: tab === item.key }"
      :aria-pressed="tab === item.key" @click="tab = item.key"
    >
      {{ item.label }} <span :class="{ zero: !item.vehicles.length }">{{ item.vehicles.length }}</span>
    </button>
  </div>
  <div v-if="tab === BUSY_TAB" class="hint">
    <p v-if="immediate">Diese Fahrzeuge verlassen ihren jetzigen Einsatz sofort. Dort fehlen sie dann.</p>
    <p v-else>Diese Fahrzeuge beenden erst ihren jetzigen Einsatz und die schon vorgemerkten, dann fahren sie direkt hierher. Bis zu {{ game.limits.followUps }} Folgeeinsätze sind je Fahrzeug möglich.</p>
    <label><input v-model="immediate" type="checkbox" /> Sofort abziehen</label>
  </div>
  <div v-if="!game.simple || text || candidates.length > 1" class="tools">
    <input v-if="!game.simple || text || candidates.length > 8" v-model="text" class="input" type="search" placeholder="Funkrufname, Typ oder Wache" aria-label="Fahrzeuge filtern" />
    <SortBar :options="[...SORTS]" :sort="ariaSort" @sort="sortBy" />
  </div>
  <section v-for="group in groups" :key="group.title">
    <h4 v-if="group.title && groups.length > 1">{{ group.title }}</h4>
    <ul>
      <li v-for="vehicle in group.vehicles" :key="vehicle.id">
        <label class="strip" :class="{ chosen: selected.has(vehicle.id), off: blocked(vehicle) }" :data-guide="vehicle.id !== firstId || selected.size || blocked(vehicle) ? undefined : 'mission-vehicle'">
          <span class="tick"><input type="checkbox" :checked="selected.has(vehicle.id)" :disabled="blocked(vehicle)" :aria-label="`${vehicle.callsign} auswählen`" @change="toggle(vehicle)" /></span>
          <span class="look"><VehicleDrawing v-if="typeOf(vehicle)" :type="typeOf(vehicle)!" :max-water="0" :height="46" :picture="pictureOf(vehicle)" /></span>
          <span class="main">
            <span class="name"><FmsBadge :status="vehicle.status" /> <b>{{ typeOf(vehicle)?.shortName }}</b> {{ vehicle.callsign }}<span v-if="needed(vehicle) && !group.title" class="tag">passt</span><span v-if="vehicle.reserve" class="tag" title="Fährt nur, wenn du es selbst auswählst">Reserve</span><PrealertTag :vehicle="vehicle" /></span>
            <span class="station">{{ station(vehicle) }}</span>
            <span v-if="helps(vehicle)" class="helps">bringt mit: {{ helps(vehicle) }}</span>
            <LoadSwitch v-if="isHome(vehicle) && tab !== BUSY_TAB && stationed.has(vehicle.buildingId)" :vehicle="vehicle" :needed="equipment" :stationed="stationed.get(vehicle.buildingId)!" />
            <span v-else-if="loaded(vehicle)">mit {{ loaded(vehicle) }}</span>
            <DroneSwitch v-if="droneChoice(typeOf(vehicle)) && tab !== BUSY_TAB" class="drone" :vehicle="vehicle" />
            <span v-if="tab === BUSY_TAB" class="muted">
              {{ game.missions.get(vehicle.missionId ?? 0)?.keyword }}
              <template v-if="vehicle.nextMissionIds.length">, danach {{ vehicle.nextMissionIds.map(keywordOf).join(', ') }}</template>
              <template v-if="full(vehicle)">. Alle {{ game.limits.followUps }} Plätze sind belegt.</template>
            </span>
          </span>
          <span v-if="times.has(vehicle.id)" class="way">
            <span class="time">{{ formatWay(seconds(vehicle)) }}</span>
            <span class="road" aria-hidden="true"><i :style="{ width: `${Math.max(3, (seconds(vehicle) / farthest) * 100)}%` }" /></span>
          </span>
          <span v-else class="way none">{{ loading ? '…' : failed ? 'Fahrzeit unbekannt' : 'keine Straßenverbindung' }}</span>
        </label>
      </li>
    </ul>
  </section>
  <p v-if="!rows.length" class="empty">Hier ist gerade kein Fahrzeug verfügbar.</p>
  <p v-if="hidden" class="hint">{{ hidden }} weiter entfernte {{ hidden === 1 ? 'Fahrzeug' : 'Fahrzeuge' }} ausgeblendet.</p>
</template>

<style scoped>
.tabs { display: flex; flex-wrap: wrap; gap: 3px; margin-bottom: 8px; }
@media (max-width: 700px) { .tabs { flex-wrap: nowrap; overflow-x: auto; } .tabs .btn { flex: none; } }
.on, .on:hover:not(:disabled) { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.zero { opacity: 0.55; }
.hint { padding: 4px 0; color: var(--text-muted); }
.tools { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 16px; margin-bottom: 8px; }
.tools .input { flex: 1 1 190px; width: auto; max-width: 300px; }
h4 { margin: 12px 0 5px; color: var(--text-muted); font: 600 15px/1.2 var(--font-head); }
section:first-of-type h4 { margin-top: 4px; }
ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
/* Einsatzstreifen: links das Kästchen, rechts die Fahrzeit. Ausgewählt rückt er ein Stück heraus. */
.strip { display: grid; grid-template-columns: 44px 100px minmax(0, 1fr) 128px; align-items: stretch; min-height: 60px; background: var(--surface-2); cursor: pointer; transition: background-color var(--quick), margin var(--calm) var(--ease); }
.strip:hover { background: var(--surface-3); }
.strip:focus-within { outline: 2px solid #fff; outline-offset: -2px; }
.strip:not(:has(:focus-visible)) { outline: 0; }
.tick { display: grid; place-items: center; background: var(--track); transition: background-color var(--quick); }
.tick input { width: 20px; height: 20px; margin: 0; cursor: inherit; accent-color: #131313; }
.tick input:focus-visible { outline: 0; }
.look { display: grid; align-items: center; padding: 4px 8px; }
.look :deep(.pack-image) { margin: 0 auto; }
.main { display: flex; flex-direction: column; justify-content: center; min-width: 0; padding: 6px 8px; font-size: 14px; line-height: 1.35; overflow-wrap: anywhere; }
.name { font-size: 15px; }
.name b { color: #fff; font: 700 17px/1.2 var(--font-head); }
.station { color: var(--text-muted); }
.helps { color: #ffe08a; }
.drone { margin-top: 4px; }
.tag { margin-left: 6px; padding: 0 5px; border: 1px solid var(--mission-enroute); border-radius: var(--radius); color: var(--mission-enroute); font-size: 11px; }
.way { display: grid; grid-template-columns: minmax(0, 1fr); align-content: center; gap: 5px; padding: 6px 12px 6px 8px; text-align: right; }
.time { color: #fff; font: 600 19px/1 var(--font-head); font-variant-numeric: tabular-nums; }
.road { height: 3px; background: var(--track); }
.road i { display: block; height: 100%; margin-left: auto; background: var(--text-muted); }
.none { color: var(--text-muted); font-size: 13px; }
.chosen, .chosen:hover { margin-inline: 8px -8px; background: #45454a; }
.chosen .tick { background: #f1efea; }
.chosen .road i { background: #fff; }
.off { cursor: not-allowed; opacity: 0.6; }
@media (max-width: 600px) {
  /* Am Handy steht die Fahrzeit unter dem Bild, damit der Name Platz hat. */
  .strip { grid-template: auto 1fr / 38px 104px minmax(0, 1fr); }
  .tick, .main { grid-row: span 2; }
  .main { grid-area: 1 / 3 / span 2; }
  .look { align-items: end; padding: 6px 4px 0; }
  .way { grid-area: 2 / 2; align-content: start; padding: 4px 8px 8px; text-align: center; }
  .time { font-size: 16px; }
  .road i { margin-inline: auto; }
  .chosen, .chosen:hover { margin-inline: 0; }
}
</style>
